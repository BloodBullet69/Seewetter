//! Shows the lake and the blocks between the wallpaper and the desktop icons, on every screen.
//!
//! The lake is one small invisible window with one pixel per scene pixel. Windows' own compositor shows it enlarged
//! in a window per screen (the "host"), which is a child of Explorer's desktop right below the icons. So only the few
//! pixels that change are ever sent. Blocks are small invisible windows of the same kind.
//!
//! Everything has to be used from one thread, the one with the message loop. Being a guest in Explorer's window ties
//! the input of both threads together: this thread must never wait for something slow, or the desktop waits as well.

use crate::{lettering::{Ink, Sheet}, plan::*};
use std::{ffi::c_void, mem::size_of, sync::atomic::{AtomicBool, AtomicU32, Ordering::Relaxed}};
use windows::{
    Win32::{Foundation::*, Graphics::{DirectComposition::*, Dwm::*, Gdi::*}, System::{LibraryLoader::*, Threading::*}, UI::WindowsAndMessaging::*},
    core::*,
};
use windows_numerics::Matrix3x2;

/// A screen as it is now.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Screen { /** Windows' name for it, like `\\.\DISPLAY1`. */ pub name: String, /** Its place on the whole desktop in pixels. */ pub area: Area, pub fit: Fit, pub ground: Ground, pub primary: bool }

/// Set when something happened that [`Desk::check`] should look at.
static STALE: AtomicBool = AtomicBool::new(false);
/// Set when Windows has thrown away the picture of the lake and wants it again.
static LOST: AtomicBool = AtomicBool::new(false);
/// How long the last wait for a missing desktop was, in milliseconds. News set it back: then it pays to look soon.
static WAIT: AtomicU32 = AtomicU32::new(0);
/// The message Explorer sends to everyone after it has started.
static EXPLORER_STARTED: AtomicU32 = AtomicU32::new(0);
/// The only timer: look again.
const AGAIN: usize = 1;
/// Explorer's windows: the desktop, the wallpaper and the icons. Tests bring their own and never touch the real ones.
const EXPLORER: [PCWSTR; 3] = if cfg!(test) { [w!("SeeFakeProgman"), w!("SeeFakeWorker"), w!("SeeFakeView")] } else { [w!("Progman"), w!("WorkerW"), w!("SHELLDLL_DefView")] };

/// The desktop with the lake on it. When it is dropped, the user's own wallpaper is to be seen again.
pub struct Desk { stage: Option<Stage>, ear: Window }

impl Desk {
    /// Prepares the desktop. Nothing is to be seen before the first [`Desk::lake`].
    /// The program has to be aware of the DPI of each screen (see build.rs), or Windows lies about sizes and blurs the picture.
    pub fn new() -> Result<Desk> {
        unsafe {
            EXPLORER_STARTED.store(RegisterWindowMessageW(w!("TaskbarCreated")), Relaxed);
            for (name, procedure) in [(EAR, listen as Procedure), (STILL, rest)] {
                RegisterClassW(&WNDCLASSW { lpfnWndProc: Some(procedure), hInstance: GetModuleHandleW(None)?.into(), lpszClassName: name, ..Default::default() });
            }
        }
        let ear = Window::new(EAR, WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW, 0, 0)?;
        let mut desk = Desk { stage: None, ear };
        desk.check();
        Ok(desk)
    }

    /// The screens, the main one first; empty while there is no desktop. [`Desk::blocks`] goes by this order.
    pub fn screens(&self) -> impl Iterator<Item = &Screen> { self.stage.iter().flat_map(|s| &s.hosts).map(|h| &h.screen) }

    /// Whether something happened since the last [`Desk::check`]. The message loop turns whenever this becomes true.
    pub fn stale(&self) -> bool { STALE.load(Relaxed) }

    /// Rebuilds what is missing after Explorer, screens or the graphics driver changed.
    /// If it returns true, everything has to be drawn again: first the blocks, then the lake.
    pub fn check(&mut self) -> bool {
        STALE.store(false, Relaxed);
        let screens = screens();
        if let Some(stage) = &mut self.stage && stage.sound(&screens) {
            let mut other = LOST.swap(false, Relaxed);
            // The taskbar may have another size now: then the blocks have to make room.
            for (host, screen) in stage.hosts.iter_mut().zip(screens) { other |= host.screen != screen; host.screen = screen; }
            if other { stage.forget(); }
            return other;
        }
        self.take_down();
        self.stage = Stage::new().ok();
        if self.stage.is_none() { self.later(); }
        self.stage.is_some()
    }

    /// Which screens have the lake; the others show the user's own wallpaper. After [`Desk::check`] has built anew, all have it.
    pub fn choose(&mut self, wanted: impl Fn(&Screen) -> bool) {
        let Some(stage) = &mut self.stage else { return };
        for host in &mut stage.hosts {
            let before = std::mem::replace(&mut host.wanted, wanted(&host.screen));
            // Before the first picture nothing may be seen anyway.
            if before != host.wanted && !stage.levels.is_empty() { host.appear(); }
        }
    }

    /// Shows the lake: [`LAKE_WIDTH`] times [`LAKE_HEIGHT`] levels. Sends only what differs from the last picture.
    pub fn lake(&mut self, levels: &[u8], palette: &Palette) {
        let Some(stage) = &mut self.stage else { return };
        if levels.len() != (LAKE_WIDTH * LAKE_HEIGHT) as usize { return; }
        stage.lake(levels, palette);
        WAIT.store(0, Relaxed);
    }

    /// Shows exactly these blocks, one list per screen; a missing list is an empty one. What stays the same is not drawn
    /// again, and other colours or places are cheap. Only a new content makes this thread wait, for two or three frames
    /// of the compositor, so it is no way to animate.
    pub fn blocks(&mut self, blocks: &[Vec<Block>], palette: &Palette) {
        let Some(stage) = &mut self.stage else { return };
        if stage.blocks(blocks, palette).is_err() { self.later(); }
    }

    /// Our own windows raise the flag when they go, which must not count as news: the next look would come at once,
    /// fail again, and so on without a pause.
    fn take_down(&mut self) {
        self.stage = None;
        STALE.store(false, Relaxed);
        LOST.store(false, Relaxed);
    }

    /// Gives up for now and has a look after a while, less and less often if it does not help.
    fn later(&mut self) {
        self.take_down();
        let wait = (WAIT.load(Relaxed) * 2).clamp(1000, 60_000);
        WAIT.store(wait, Relaxed);
        unsafe { SetTimer(Some(self.ear.0), AGAIN, wait, None); }
    }
}

/// All that has to be built anew when Explorer or the screens change.
struct Stage { home: Home, hosts: Vec<Host>, lake: Window, levels: Vec<u8>, palette: Palette, device: IDCompositionDevice }

impl Stage {
    fn new() -> Result<Stage> {
        let home = Home::find().ok_or_else(Error::empty)?;
        unsafe {
            let device: IDCompositionDevice = compositor()?;
            let lake = Window::source(LAKE_WIDTH, LAKE_HEIGHT)?;
            SetLayeredWindowAttributes(lake.0, COLORREF(0), 255, LWA_ALPHA)?;
            let _ = ShowWindow(lake.0, SW_SHOWNOACTIVATE);
            let picture = device.CreateSurfaceFromHwnd(lake.0)?;
            let hosts = screens().into_iter().map(|s| Host::new(&device, &picture, &home, s)).collect::<Result<Vec<_>>>()?;
            device.Commit()?;
            if hosts.is_empty() { return Err(Error::empty()); }
            Ok(Stage { home, hosts, lake, levels: vec![], palette: [0; 5], device })
        }
    }

    /// Whether all of it is still there and in the right place for these screens. Puts the hosts below the icons again if they are not.
    fn sound(&self, screens: &[Screen]) -> bool {
        let alive = unsafe { self.device.CheckDeviceState() }.is_ok_and(|valid| valid.as_bool());
        let same = alive && Home::look() == Some(self.home) && screens.len() == self.hosts.len() && screens.iter().zip(&self.hosts).all(|(s, h)| *s == Screen { ground: s.ground, ..h.screen.clone() });
        same && self.hosts.iter().all(|h| h.window.area() == Some(h.screen.area))
            && (self.home.holds(&self.hosts) || self.hosts.iter().all(|h| self.home.place(h.window.0, h.screen.area).is_ok()))
    }

    /// Has everything sent again, but into the same windows, so that nothing flickers.
    fn forget(&mut self) {
        self.levels.clear();
        for shown in self.hosts.iter_mut().flat_map(|h| &mut h.blocks) { shown.palette = [u32::MAX; 5]; }
    }

    fn lake(&mut self, levels: &[u8], palette: &Palette) {
        #[repr(C)]
        struct Info { head: BITMAPINFOHEADER, colours: Palette }
        let first = self.levels.is_empty();
        let changed: Vec<Area> = if first || self.palette != *palette {
            vec![Area { left: 0, top: 0, right: LAKE_WIDTH, bottom: LAKE_HEIGHT }]
        } else {
            changes(&self.levels, levels).collect()
        };
        if changed.is_empty() { return; }
        let sent = unsafe {
            let dc = GetDC(Some(self.lake.0));
            let sent = changed.iter().all(|part| {
                let head = BITMAPINFOHEADER {
                    biSize: size_of::<BITMAPINFOHEADER>() as u32, biWidth: LAKE_WIDTH, biHeight: -part.height(), biPlanes: 1, biBitCount: 8,
                    biClrUsed: palette.len() as u32, ..Default::default()
                };
                let (info, rows) = (Info { head, colours: *palette }, &levels[(part.top * LAKE_WIDTH) as usize..]);
                let (width, height) = (part.width() as u32, part.height() as u32);
                SetDIBitsToDevice(dc, part.left, part.top, width, height, part.left, 0, 0, height, rows.as_ptr() as _, &info as *const Info as _, DIB_RGB_COLORS) != 0
            });
            ReleaseDC(Some(self.lake.0), dc);
            sent
        };
        self.levels.clear();
        // Without a picture to compare with, the next one is sent as a whole.
        if !sent { return; }
        self.levels.extend_from_slice(levels);
        self.palette = *palette;
        if first { self.appear(); }
    }

    fn blocks(&mut self, blocks: &[Vec<Block>], palette: &Palette) -> Result<()> {
        let mut old = vec![];
        for (i, host) in self.hosts.iter_mut().enumerate() {
            old.extend(host.show(&self.device, blocks.get(i).map_or(&[], Vec::as_slice), palette)?);
        }
        unsafe {
            // Up to here nothing is to be seen of it; all screens change in one step and wait only once.
            // The compositor has to know the new windows, or a changed block would be missing for a frame.
            if !old.is_empty() { let _ = GdiFlush(); let _ = DwmFlush(); }
            self.device.Commit()?;
            // The windows of the old ones must outlive the frame that still shows them.
            if !old.is_empty() { let _ = self.device.WaitForCommitCompletion(); }
        }
        Ok(())
    }

    /// Only with a picture in it, or the desktop would be black for a moment.
    fn appear(&self) {
        unsafe {
            let _ = GdiFlush();
            let _ = DwmFlush();
            // A new window is asked to paint itself once; that is done, and later on it means that the picture is lost.
            let _ = ValidateRect(Some(self.lake.0), None);
            for host in &self.hosts { host.appear(); }
        }
    }
}

/// The changed parts of the picture: per band of rows the rows and columns between the first and the last change.
fn changes<'a>(old: &'a [u8], new: &'a [u8]) -> impl Iterator<Item = Area> + 'a {
    const BAND: usize = 16;
    let width = LAKE_WIDTH as usize;
    old.chunks(width * BAND).zip(new.chunks(width * BAND)).enumerate().filter_map(move |(band, (old, new))| {
        let mut found: Option<Area> = None;
        for (y, (a, b)) in old.chunks(width).zip(new.chunks(width)).enumerate() {
            if a == b { continue; }
            let differs = |(p, q): (&u8, &u8)| p != q;
            let left = a.iter().zip(b).position(differs).unwrap_or(0) as i32;
            let right = a.iter().zip(b).rposition(differs).unwrap_or(0) as i32 + 1;
            let y = (band * BAND + y) as i32;
            let so_far = found.unwrap_or(Area { left, top: y, right, bottom: y });
            found = Some(Area { left: so_far.left.min(left), right: so_far.right.max(right), bottom: y + 1, ..so_far });
        }
        found
    })
}

/// A function of a library that brings others along. Were it loaded at the start like all the rest, Windows would look for those others
/// beside our program first, where somebody may have put something. Once `main` has begun it no longer does.
pub fn late(library: PCWSTR, name: PCSTR) -> Result<unsafe extern "system" fn() -> isize> {
    // Loaded once and then only found again; it stays for good, like all others.
    unsafe { GetProcAddress(GetModuleHandleW(library).or_else(|_| LoadLibraryExW(library, None, LOAD_LIBRARY_SEARCH_SYSTEM32))?, name) }.ok_or_else(Error::from_thread)
}

/// What the compositor of Windows needs to work for us.
fn compositor() -> Result<IDCompositionDevice> {
    unsafe {
        // SAFETY: the signature is that of dcomp.h.
        let create: unsafe extern "system" fn(*mut c_void, *const GUID, *mut *mut c_void) -> HRESULT = std::mem::transmute(late(w!("dcomp.dll"), s!("DCompositionCreateDevice"))?);
        let mut device = std::ptr::null_mut();
        create(std::ptr::null_mut(), &IDCompositionDevice::IID, &mut device).ok()?;
        if device.is_null() { Err(Error::empty()) } else { Ok(IDCompositionDevice::from_raw(device)) }
    }
}

/// What covers one screen: the lake and the blocks on it.
struct Host { screen: Screen, wanted: bool, blocks: Vec<Shown>, root: IDCompositionVisual, lake: IDCompositionVisual, _target: IDCompositionTarget, window: Window }

impl Host {
    fn new(device: &IDCompositionDevice, picture: &IUnknown, home: &Home, screen: Screen) -> Result<Host> {
        unsafe {
            // Only a layered window is seen inside the desktop of Windows 11 24H2 and later. It has to be made as a
            // window of its own and moved in afterwards; made as a child right away it would need another entry in the manifest.
            // It never paints itself: without a surface of its own the compositor saves about 30 MB.
            let look = WS_EX_LAYERED | WS_EX_NOREDIRECTIONBITMAP | WS_EX_TRANSPARENT | WS_EX_NOACTIVATE | WS_EX_NOPARENTNOTIFY;
            let window = Window::new(STILL, look, 1, 1)?;
            SetLayeredWindowAttributes(window.0, COLORREF(0), 255, LWA_ALPHA)?;
            SetWindowLongPtrW(window.0, GWL_STYLE, (WS_CHILD | WS_DISABLED).0 as isize);
            SetParent(window.0, Some(home.parent))?;
            home.place(window.0, screen.area)?;
            let target = device.CreateTargetForHwnd(window.0, true)?;
            let (root, lake) = (device.CreateVisual()?, device.CreateVisual()?);
            let Fit { scale, left, top, .. } = screen.fit;
            enlarge(&lake, scale, (-left * scale, -top * scale))?;
            lake.SetContent(picture)?;
            root.AddVisual(&lake, false, None)?;
            target.SetRoot(&root)?;
            Ok(Host { screen, wanted: true, blocks: vec![], root, lake, _target: target, window })
        }
    }

    /// Shows the window, or hides it where nobody wants the lake.
    fn appear(&self) { unsafe { let _ = ShowWindow(self.window.0, if self.wanted { SW_SHOWNOACTIVATE } else { SW_HIDE }); } }

    /// Prepares the blocks for the next commit and returns those that are no longer needed after it.
    fn show(&mut self, device: &IDCompositionDevice, blocks: &[Block], palette: &Palette) -> Result<Vec<Shown>> {
        let scale = self.screen.fit.scale;
        let mut old = std::mem::take(&mut self.blocks);
        // Without a reference "not above" means: in front of all others.
        unsafe { self.root.RemoveAllVisuals()?; self.root.AddVisual(&self.lake, false, None)?; }
        for block in blocks {
            let mut shown = match old.iter().position(|s| alike(&s.block, block)) {
                Some(i) => old.remove(i),
                None => Shown::new(device, block, palette, scale)?,
            };
            // If this fails, the old colours stay, and the next call tries again.
            if shown.palette != *palette { let _ = shown.paint(palette); }
            shown.block.at = block.at;
            unsafe {
                shown.visual.SetOffsetX2((block.at.0 * scale) as f32)?;
                shown.visual.SetOffsetY2((block.at.1 * scale) as f32)?;
                self.root.AddVisual(&shown.visual, false, None)?;
            }
            self.blocks.push(shown);
        }
        Ok(old)
    }
}

/// Whether two blocks look the same, wherever they are.
fn alike(a: &Block, b: &Block) -> bool {
    a.tile.width == b.tile.width && a.tile.height == b.tile.height && a.tile.levels == b.tile.levels && a.lines == b.lines
}

/// Enlarges a visual without smoothing and puts it somewhere, in screen pixels.
fn enlarge(visual: &IDCompositionVisual, scale: i32, at: (i32, i32)) -> Result<()> {
    unsafe {
        visual.SetBitmapInterpolationMode(DCOMPOSITION_BITMAP_INTERPOLATION_MODE_NEAREST_NEIGHBOR)?;
        visual.SetTransform2(&Matrix3x2 { m11: scale as f32, m12: 0.0, m21: 0.0, m22: scale as f32, m31: at.0 as f32, m32: at.1 as f32 })
    }
}

/// A block on the screen: its pixel art from the upper left corner on, enlarged like the lake, and above it the writing.
struct Shown { block: Block, inks: Vec<Ink>, palette: Palette, visual: IDCompositionVisual, tile: Option<Window>, writing: Option<Window> }

impl Shown {
    fn new(device: &IDCompositionDevice, block: &Block, palette: &Palette, scale: i32) -> Result<Shown> {
        let inks: Vec<Ink> = block.lines.iter().filter_map(|line| Ink::new(line, scale)).collect();
        let (whole, sized) = (whole(&inks), |w, h| (w > 0 && h > 0).then(|| Window::source(w, h)).transpose());
        let (tile, writing) = (sized(block.tile.width, block.tile.height)?, sized(whole.width(), whole.height())?);
        let mut shown = Shown { block: block.clone(), inks, palette: *palette, visual: unsafe { device.CreateVisual()? }, tile, writing };
        shown.paint(palette)?;
        for (window, scale, at) in [(&shown.tile, scale, (0, 0)), (&shown.writing, 1, (whole.left, whole.top))] {
            let Some(window) = window else { continue };
            unsafe {
                let _ = ShowWindow(window.0, SW_SHOWNOACTIVATE);
                let part = device.CreateVisual()?;
                enlarge(&part, scale, at)?;
                part.SetContent(&device.CreateSurfaceFromHwnd(window.0)?)?;
                shown.visual.AddVisual(&part, false, None)?;
            }
        }
        Ok(shown)
    }

    /// Colours the windows. New colours go into the same windows, so nobody has to wait.
    fn paint(&mut self, palette: &Palette) -> Result<()> {
        let colour = |level: u8| palette.get(level as usize).copied();
        if let Some(window) = &self.tile {
            let tile = &self.block.tile;
            let mut sheet = Sheet::new(tile.width, tile.height).ok_or_else(Error::empty)?;
            for (pixel, &level) in sheet.pixels().iter_mut().zip(&tile.levels) { *pixel = colour(level).map_or(0, |c| c | 0xff00_0000); }
            window.fill(&sheet)?;
        }
        if let Some(window) = &self.writing {
            let whole = whole(&self.inks);
            let mut sheet = Sheet::new(whole.width(), whole.height()).ok_or_else(Error::empty)?;
            for ink in &self.inks { sheet.lay(ink, (whole.left, whole.top), colour(ink.level).unwrap_or(0xffffff)); }
            window.fill(&sheet)?;
        }
        self.palette = *palette;
        Ok(())
    }
}

/// Only as large as the writing: at full resolution every pixel counts.
fn whole(inks: &[Ink]) -> Area {
    let join = |a: Area, b: Area| Area { left: a.left.min(b.left), top: a.top.min(b.top), right: a.right.max(b.right), bottom: a.bottom.max(b.bottom) };
    inks.iter().map(|ink| ink.place).reduce(join).unwrap_or_default()
}

/// Where in Explorer's desktop the hosts live.
#[derive(Clone, Copy, PartialEq, Eq)]
struct Home { parent: HWND, /** The icons, if they are in the same window and have to stay above. */ icons: Option<HWND> }

impl Home {
    /// Asks Explorer to make room between wallpaper and icons if there is none yet.
    fn find() -> Option<Home> {
        Home::look().or_else(|| unsafe {
            let desktop = FindWindowW(EXPLORER[0], None).ok()?;
            SendMessageTimeoutW(desktop, 0x052C, WPARAM(0xD), LPARAM(1), SMTO_ABORTIFHUNG, 1000, None);
            Home::look()
        })
    }

    fn look() -> Option<Home> {
        let icons = |window| unsafe { FindWindowExW(Some(window), None, EXPLORER[2], None).ok() };
        unsafe {
            let desktop = FindWindowW(EXPLORER[0], None).ok()?;
            // Windows 11 24H2 and later: icons and wallpaper are layers of one window.
            let layers = GetWindowLongPtrW(desktop, GWL_EXSTYLE) as u32 & WS_EX_NOREDIRECTIONBITMAP.0 != 0;
            if layers { return icons(desktop).map(|icons| Home { parent: desktop, icons: Some(icons) }); }
            // Before that: the icons have a window of their own, and the next visible one of its kind is the wallpaper.
            let next = |after| FindWindowExW(None, after, EXPLORER[1], None).ok();
            let mut above = next(None)?;
            while icons(above).is_none() { above = next(Some(above))?; }
            let mut wallpaper = next(Some(above))?;
            while !IsWindowVisible(wallpaper).as_bool() { wallpaper = next(Some(wallpaper))?; }
            Some(Home { parent: wallpaper, icons: None })
        }
    }

    /// Puts a host over a screen, right below the icons.
    fn place(&self, window: HWND, area: Area) -> Result<()> {
        let mut corner = POINT { x: area.left, y: area.top };
        unsafe {
            ScreenToClient(self.parent, &mut corner).ok()?;
            SetWindowPos(window, Some(self.icons.unwrap_or(HWND_TOP)), corner.x, corner.y, area.width(), area.height(), SWP_NOACTIVATE)
        }
    }

    /// Whether the hosts, and nothing else, come right below the icons.
    fn holds(&self, hosts: &[Host]) -> bool {
        let mut next = match self.icons { Some(icons) => unsafe { GetWindow(icons, GW_HWNDNEXT) }, None => unsafe { GetWindow(self.parent, GW_CHILD) } };
        hosts.iter().all(|_| {
            let Ok(window) = next else { return false };
            next = unsafe { GetWindow(window, GW_HWNDNEXT) };
            hosts.iter().any(|h| h.window.0 == window)
        })
    }
}

/// All screens, the main one first, the others from left to right.
fn screens() -> Vec<Screen> {
    extern "system" fn each(monitor: HMONITOR, _: HDC, _: *mut RECT, found: LPARAM) -> BOOL {
        let mut info = MONITORINFOEXW::default();
        info.monitorInfo.cbSize = size_of::<MONITORINFOEXW>() as u32;
        // `found` is the vector below, which waits for the enumeration to end.
        unsafe {
            if GetMonitorInfoW(monitor, &mut info.monitorInfo).as_bool() {
                let area = |r: RECT| Area { left: r.left, top: r.top, right: r.right, bottom: r.bottom };
                let (whole, work) = (area(info.monitorInfo.rcMonitor), area(info.monitorInfo.rcWork));
                let fit = fit(whole.width(), whole.height());
                let name = info.szDevice.split(|c| *c == 0).next().map(String::from_utf16_lossy).unwrap_or_default();
                let primary = info.monitorInfo.dwFlags & MONITORINFOF_PRIMARY != 0;
                (*(found.0 as *mut Vec<Screen>)).push(Screen { name, area: whole, fit, ground: ground(&fit, whole, work), primary });
            }
        }
        TRUE
    }
    let mut found: Vec<Screen> = vec![];
    unsafe { let _ = EnumDisplayMonitors(None, None, Some(each), LPARAM(&raw mut found as isize)); }
    found.sort_by_key(|s| (!s.primary, s.area.left, s.area.top));
    found
}

type Procedure = unsafe extern "system" fn(HWND, u32, WPARAM, LPARAM) -> LRESULT;
const EAR: PCWSTR = w!("SeewetterEar");
const STILL: PCWSTR = w!("SeewetterLake");

/// A window that goes away with its owner.
struct Window(HWND);

impl Window {
    fn new(class: PCWSTR, look: WINDOW_EX_STYLE, width: i32, height: i32) -> Result<Window> {
        unsafe { CreateWindowExW(look, class, None, WS_POPUP, 0, 0, width, height, None, None, Some(GetModuleHandleW(None)?.into()), None).map(Window) }
    }

    /// A window that is never seen itself, only what the compositor makes of it.
    fn source(width: i32, height: i32) -> Result<Window> {
        let window = Window::new(STILL, WS_EX_LAYERED | WS_EX_TRANSPARENT | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW, width, height)?;
        let on = TRUE;
        // If this fails, the window must not be used: it would lie on top of the user's work.
        unsafe { DwmSetWindowAttribute(window.0, DWMWA_CLOAK, &on as *const BOOL as *const c_void, size_of::<BOOL>() as u32)?; }
        Ok(window)
    }

    /// Gives a source its picture, with holes where the sheet has some.
    fn fill(&self, sheet: &Sheet) -> Result<()> {
        let ((cx, cy), corner) = (sheet.size(), POINT::default());
        let blend = BLENDFUNCTION { BlendOp: AC_SRC_OVER as u8, SourceConstantAlpha: 255, AlphaFormat: AC_SRC_ALPHA as u8, ..Default::default() };
        unsafe { UpdateLayeredWindow(self.0, None, None, Some(&SIZE { cx, cy }), Some(sheet.dc()), Some(&corner), COLORREF(0), Some(&blend), ULW_ALPHA) }
    }

    fn area(&self) -> Option<Area> {
        let mut at = RECT::default();
        unsafe { GetWindowRect(self.0, &mut at).ok()?; }
        Some(Area { left: at.left, top: at.top, right: at.right, bottom: at.bottom })
    }
}

impl Drop for Window {
    fn drop(&mut self) { unsafe { let _ = DestroyWindow(self.0); } }
}

/// Raises the flag and has the message loop turn once, so that it is seen.
fn report() {
    STALE.store(true, Relaxed);
    unsafe { let _ = PostThreadMessageW(GetCurrentThreadId(), WM_NULL, WPARAM(0), LPARAM(0)); }
}

/// The hidden window that hears what Windows tells everyone.
unsafe extern "system" fn listen(window: HWND, message: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    let news = [WM_DISPLAYCHANGE, WM_SETTINGCHANGE, WM_DWMCOMPOSITIONCHANGED, EXPLORER_STARTED.load(Relaxed)];
    unsafe {
        if message == WM_TIMER { let _ = KillTimer(Some(window), AGAIN); report(); return LRESULT(0); }
        if news.contains(&message) {
            WAIT.store(0, Relaxed);
            report();
            // Explorer hears it at the same time and needs a moment to rearrange its own windows.
            SetTimer(Some(window), AGAIN, 1500, None);
        }
        DefWindowProcW(window, message, w, l)
    }
}

/// All other windows have nothing to do. Two things are worth a word: the end of a host, because Explorer took it along
/// (of that a guest hears nothing but the very last message), and a request to paint the lake, because then Windows has
/// lost its picture. The windows of blocks are never asked.
unsafe extern "system" fn rest(window: HWND, message: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    unsafe {
        let host = GetWindowLongPtrW(window, GWL_STYLE) as u32 & WS_CHILD.0 != 0;
        match message {
            WM_ERASEBKGND => return LRESULT(1),
            WM_NCDESTROY if host => report(),
            WM_PAINT if !host => { LOST.store(true, Relaxed); report(); }
            _ => {}
        }
        DefWindowProcW(window, message, w, l)
    }
}

#[cfg(test)]
pub mod tests {
    use super::*;

    #[test]
    fn fits_every_screen() {
        let cases = [
            ((1920, 1080), Fit { scale: 4, left: 16, top: 18, width: 480, height: 270 }),
            ((2560, 1440), Fit { scale: 5, left: 0, top: 0, width: 512, height: 288 }),
            ((3840, 2160), Fit { scale: 8, left: 16, top: 18, width: 480, height: 270 }),
            ((3440, 1440), Fit { scale: 7, left: 10, top: 82, width: 492, height: 206 }),
            ((5120, 1440), Fit { scale: 10, left: 0, top: 144, width: 512, height: 144 }),
            ((1366, 768), Fit { scale: 3, left: 28, top: 32, width: 456, height: 256 }),
            ((1080, 1920), Fit { scale: 7, left: 178, top: 13, width: 155, height: 275 }),
            ((3000, 2000), Fit { scale: 7, left: 41, top: 2, width: 429, height: 286 }),
        ];
        for ((width, height), expected) in cases {
            let found = fit(width, height);
            assert_eq!(found, expected, "{width}x{height}");
            // No gap, and nothing smaller would do.
            assert!(found.width * found.scale >= width && found.height * found.scale >= height);
            assert!(found.left >= 0 && found.top >= 0 && found.left + found.width <= LAKE_WIDTH);
            assert_eq!(found.top + found.height, LAKE_HEIGHT);
            let less = found.scale - 1;
            assert!(LAKE_WIDTH * less < width || LAKE_HEIGHT * less < height);
        }
    }

    #[test]
    fn finds_only_what_changed() {
        let old = vec![0; (LAKE_WIDTH * LAKE_HEIGHT) as usize];
        assert_eq!(changes(&old, &old).count(), 0);
        let mut new = old.clone();
        for (x, y) in [(100, 17), (90, 20), (511, 287), (0, 287)] { new[(y * LAKE_WIDTH + x) as usize] = 3; }
        let found: Vec<Area> = changes(&old, &new).collect();
        assert_eq!(found, [Area { left: 90, top: 17, right: 101, bottom: 21 }, Area { left: 0, top: 287, right: 512, bottom: 288 }]);
    }

    #[test]
    fn finds_functions_late() {
        assert!(compositor().is_ok());
        assert!(late(w!("dcomp.dll"), s!("NoSuchFunction")).is_err() && late(w!("nosuch.dll"), s!("x")).is_err());
    }

    #[test]
    fn a_moved_block_looks_the_same() {
        let line = Line { text: "13°".into(), x: 0.0, baseline: 8.0, size: 6.0, level: 3, align: Align::Left };
        let a = Block { lines: vec![line.clone()], at: (3, 4), ..Default::default() };
        assert!(alike(&a, &Block { at: (9, 9), ..a.clone() }));
        assert!(!alike(&a, &Block { lines: vec![Line { text: "14°".into(), ..line }], ..a.clone() }));
        assert!(!alike(&a, &Block { tile: Tile { width: 1, height: 1, levels: vec![0] }, ..a.clone() }));
    }

    /// A desktop like that of Windows 11 24H2, never shown. All tests with windows share what is static, so one at a time.
    pub struct Explorer { desktop: Window, _alone: std::sync::MutexGuard<'static, ()> }

    pub fn explorer() -> Explorer {
        static ALONE: std::sync::Mutex<()> = std::sync::Mutex::new(());
        unsafe extern "system" fn nothing(window: HWND, message: u32, w: WPARAM, l: LPARAM) -> LRESULT { unsafe { DefWindowProcW(window, message, w, l) } }
        let _alone = ALONE.lock().unwrap_or_else(|e| e.into_inner());
        WAIT.store(0, Relaxed);
        for name in EXPLORER { unsafe { RegisterClassW(&WNDCLASSW { lpfnWndProc: Some(nothing), lpszClassName: name, ..Default::default() }); } }
        let desktop = Window::new(EXPLORER[0], WS_EX_NOREDIRECTIONBITMAP | WS_EX_TOOLWINDOW, 100, 100).unwrap();
        unsafe { CreateWindowExW(WINDOW_EX_STYLE(0), EXPLORER[2], None, WS_CHILD, 0, 0, 100, 100, Some(desktop.0), None, None, None).unwrap(); }
        Explorer { desktop, _alone }
    }

    /// Turns the message loop for a while and counts how often it would have to check; `answer` does so.
    fn turn(desk: &mut Desk, milliseconds: u64, mut answer: impl FnMut(&mut Desk)) -> u32 {
        let (end, mut message, mut count) = (std::time::Instant::now() + std::time::Duration::from_millis(milliseconds), MSG::default(), 0);
        while std::time::Instant::now() < end {
            if unsafe { PeekMessageW(&mut message, None, 0, 0, PM_REMOVE) }.as_bool() {
                unsafe { DispatchMessageW(&message); }
                if desk.stale() { count += 1; answer(desk); }
            } else {
                std::thread::sleep(std::time::Duration::from_millis(5));
            }
        }
        count
    }

    fn picture(level: u8) -> Vec<u8> { vec![level; (LAKE_WIDTH * LAKE_HEIGHT) as usize] }
    fn tile(level: u8) -> Block { Block { tile: Tile { width: 4, height: 4, levels: vec![level; 16] }, ..Default::default() } }
    /// Far more pixels than Windows can hold, so that building fails while the hosts are there.
    fn impossible() -> Block { Block { tile: Tile { width: 1 << 20, height: 1 << 20, levels: vec![] }, ..Default::default() } }
    const COLOURS: Palette = [0x102030, 0x405060, 0x708090, 0xe0e0c0, 0xffffff];

    #[test]
    fn waits_after_a_failure() {
        let _explorer = explorer();
        let mut desk = Desk::new().unwrap();
        desk.lake(&picture(1), &COLOURS);
        let draw = |desk: &mut Desk| if desk.check() { desk.blocks(&[vec![impossible()]], &COLOURS); desk.lake(&picture(1), &COLOURS) };
        desk.blocks(&[vec![impossible()]], &COLOURS);
        assert_eq!(desk.screens().count(), 0);
        assert_eq!(turn(&mut desk, 700, draw), 0);
        // After one second, and then not before two more.
        assert_eq!(turn(&mut desk, 1500, draw), 1);
        assert_eq!(WAIT.load(Relaxed), 2000);
    }

    #[test]
    fn news_shorten_the_wait() {
        let explorer = explorer();
        let mut desk = Desk::new().unwrap();
        drop(explorer.desktop);
        WAIT.store(16_000, Relaxed);
        assert!(!desk.check());
        assert_eq!(WAIT.load(Relaxed), 32_000);
        unsafe { SendMessageW(desk.ear.0, EXPLORER_STARTED.load(Relaxed), None, None); }
        assert!(desk.stale() && !desk.check());
        assert_eq!(WAIT.load(Relaxed), 1000);
        assert_eq!(turn(&mut desk, 1300, |desk| { desk.check(); }), 1);
    }

    #[test]
    fn replaces_a_lost_picture() {
        let _explorer = explorer();
        let mut desk = Desk::new().unwrap();
        desk.blocks(&[vec![tile(3)]], &COLOURS);
        desk.lake(&picture(1), &COLOURS);
        assert_eq!(turn(&mut desk, 200, |desk| { desk.check(); }), 0, "no needless work at the start");
        let lake = desk.stage.as_ref().unwrap().lake.0;
        let look = |black: bool| unsafe {
            let dc = GetDC(Some(lake));
            if black { let _ = PatBlt(dc, 0, 0, LAKE_WIDTH, LAKE_HEIGHT, BLACKNESS); }
            let colour = GetPixel(dc, 100, 100).0;
            ReleaseDC(Some(lake), dc);
            colour
        };
        assert_eq!((look(false), look(true)), (0x605040, 0));
        unsafe { let _ = InvalidateRect(Some(lake), None, false); }
        let mut again = false;
        assert_eq!(turn(&mut desk, 200, |desk| { again = desk.check(); desk.blocks(&[vec![tile(3)]], &COLOURS); desk.lake(&picture(1), &COLOURS) }), 1);
        assert!(again && !desk.check());
        assert_eq!(look(false), 0x605040);
        assert_eq!(desk.stage.as_ref().unwrap().lake.0, lake, "the same window, so nothing flickered");
    }

    #[test]
    fn a_new_taskbar_only_moves_the_blocks() {
        let _explorer = explorer();
        let mut desk = Desk::new().unwrap();
        desk.lake(&picture(1), &COLOURS);
        let host = desk.stage.as_ref().unwrap().hosts[0].window.0;
        assert!(!desk.check());
        desk.stage.as_mut().unwrap().hosts[0].screen.ground.taken.bottom += 5;
        assert!(desk.check() && !desk.check());
        assert_eq!(desk.stage.as_ref().unwrap().hosts[0].window.0, host, "the same window, so nothing flickered");
    }

    #[test]
    fn remembers_only_what_was_sent() {
        let _explorer = explorer();
        let mut desk = Desk::new().unwrap();
        desk.lake(&picture(1), &COLOURS);
        let stage = desk.stage.as_mut().unwrap();
        assert_eq!(stage.levels, picture(1));
        // A window that is gone cannot be drawn on.
        stage.lake = Window(HWND(1 as _));
        stage.lake(&picture(2), &COLOURS);
        assert!(stage.levels.is_empty());
    }

    #[test]
    fn colours_and_places_change_in_the_same_windows() {
        let _explorer = explorer();
        let mut desk = Desk::new().unwrap();
        let line = Line { text: "13°".into(), x: 0.0, baseline: 8.0, size: 6.0, level: 3, align: Align::Left };
        let (a, b) = (Block { lines: vec![line], ..tile(1) }, tile(2));
        let windows = |desk: &Desk| -> Vec<_> {
            desk.stage.as_ref().unwrap().hosts[0].blocks.iter().map(|s| [&s.tile, &s.writing].map(|w| w.as_ref().map(|w| w.0))).collect()
        };
        desk.blocks(&[vec![a.clone(), b.clone()]], &COLOURS);
        let before = windows(&desk);
        assert!(before[0][1].is_some() && before[1][1].is_none());
        let moved = Block { at: (9, 9), ..a.clone() };
        desk.blocks(&[vec![moved, b.clone()]], &[1, 2, 3, 4, 5]);
        assert_eq!(windows(&desk), before);
        assert!(desk.stage.as_ref().unwrap().hosts[0].blocks.iter().all(|s| s.palette == [1, 2, 3, 4, 5]));
        // One goes, the other stays; then a new one takes its place.
        desk.blocks(&[vec![b.clone()]], &COLOURS);
        assert_eq!(windows(&desk), before[1..]);
        desk.blocks(&[vec![b, tile(3)]], &COLOURS);
        assert_eq!(windows(&desk)[0], before[1]);
        desk.blocks(&[], &COLOURS);
        assert!(windows(&desk).is_empty());
    }

    #[test]
    fn shows_the_lake_only_where_it_is_wanted() {
        let _explorer = explorer();
        let mut desk = Desk::new().unwrap();
        // The stand-in for the desktop is never shown, so only the windows' own wish counts.
        let shown = |desk: &Desk| unsafe { GetWindowLongPtrW(desk.stage.as_ref().unwrap().hosts[0].window.0, GWL_STYLE) as u32 & WS_VISIBLE.0 != 0 };
        desk.choose(|screen| !screen.primary);
        desk.lake(&picture(1), &COLOURS);
        assert!(!shown(&desk));
        desk.choose(|_| true);
        assert!(shown(&desk));
        desk.choose(|_| false);
        assert!(!shown(&desk) && !desk.check(), "a hidden one is still sound");
    }

    #[test]
    fn knows_the_real_size_of_the_screens() {
        // Says whether the manifest from build.rs is in the program.
        use windows::Win32::UI::HiDpi::*;
        assert!(unsafe { AreDpiAwarenessContextsEqual(GetThreadDpiAwarenessContext(), DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2) }.as_bool());
    }
}
