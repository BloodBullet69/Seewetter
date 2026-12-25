//! What the window needs from Windows itself: that there is only one, where it opens, its icon and the colour of its title bar.

use crate::{look::Look, plan::Area};
use slint::{ComponentHandle, PhysicalPosition, PhysicalSize, winit_030::{WinitWindowAccessor, winit::{platform::windows::WindowAttributesExtWindows, raw_window_handle::{HasWindowHandle, RawWindowHandle}, window::WindowAttributes}}};
use std::{mem::size_of, thread::sleep, time::Duration};
use windows::{
    Win32::{
        Foundation::*,
        Graphics::{Dwm::{DWMWA_CAPTION_COLOR, DWMWA_TEXT_COLOR, DwmSetWindowAttribute}, Gdi::*},
        System::{LibraryLoader::GetModuleHandleW, Threading::CreateMutexW},
        UI::{Accessibility::{HCF_HIGHCONTRASTON, HIGHCONTRASTW}, HiDpi::*, WindowsAndMessaging::*},
    },
    core::{HSTRING, PCWSTR, w},
};

/// Name of our kind of window; nobody else has it.
const CLASS: &str = "Seewetter.Settings";

/// Says that this is the only settings window, until it goes.
pub struct Only(HANDLE);

impl Only {
    /// None if there is a window already: then that one has come to the front.
    pub fn claim() -> Option<Only> {
        let (mutex, error) = unsafe { (CreateMutexW(None, false, w!("Local\\SeewetterSettingsWindow")), GetLastError()) };
        if let Ok(mutex) = mutex { let only = Only(mutex); if error != ERROR_ALREADY_EXISTS { return Some(only); } }
        // It may only just be opening.
        for _ in 0..50 {
            if let Ok(window) = unsafe { FindWindowW(&HSTRING::from(CLASS), None) } && unsafe { IsWindowVisible(window) }.as_bool() {
                unsafe {
                    if IsIconic(window).as_bool() { let _ = ShowWindow(window, SW_RESTORE); }
                    let _ = SetForegroundWindow(window);
                }
                break;
            }
            sleep(Duration::from_millis(100));
        }
        None
    }
}

impl Drop for Only {
    fn drop(&mut self) { let _ = unsafe { CloseHandle(self.0) }; }
}

/// A monitor: all of it and what the taskbar leaves free, in screen pixels, and how much larger than usual things are on it.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Monitor { pub whole: Area, pub work: Area, pub scale: f32 }

impl Monitor {
    fn of(monitor: HMONITOR) -> Option<Monitor> {
        let mut info = MONITORINFO { cbSize: size_of::<MONITORINFO>() as u32, ..Default::default() };
        let (mut dpi, mut same) = (96, 96);
        unsafe {
            if !GetMonitorInfoW(monitor, &mut info).as_bool() { return None; }
            let _ = GetDpiForMonitor(monitor, MDT_EFFECTIVE_DPI, &mut dpi, &mut same);
        }
        let area = |r: RECT| Area { left: r.left, top: r.top, right: r.right, bottom: r.bottom };
        Some(Monitor { whole: area(info.rcMonitor), work: area(info.rcWork), scale: dpi as f32 / 96. })
    }

    /// The one with the icons and the writing.
    pub fn main() -> Option<Monitor> {
        #[cfg(feature = "fake")]
        if let Some(pretended) = crate::fake::monitor() { return Some(pretended); }
        Monitor::of(unsafe { MonitorFromPoint(POINT::default(), MONITOR_DEFAULTTOPRIMARY) })
    }

    /// The one where somebody has just clicked.
    pub fn here() -> Option<Monitor> {
        #[cfg(feature = "fake")]
        if let Some(pretended) = crate::fake::monitor() { return Some(pretended); }
        let mut at = POINT::default();
        unsafe { GetCursorPos(&mut at) }.ok()?;
        Monitor::of(unsafe { MonitorFromPoint(at, MONITOR_DEFAULTTOPRIMARY) })
    }
}

/// How much larger a window is than what is inside, at this monitor.
fn around(monitor: &Monitor) -> (i32, i32) {
    let mut frame = RECT::default();
    let _ = unsafe { AdjustWindowRectExForDpi(&mut frame, WS_OVERLAPPEDWINDOW, false, WINDOW_EX_STYLE(0), (monitor.scale * 96.).round() as u32) };
    (frame.right - frame.left, frame.bottom - frame.top)
}

/// The largest size inside of a window on this monitor.
pub fn room(monitor: &Monitor) -> (i32, i32) { let (across, down) = around(monitor); (monitor.work.width() - across, monitor.work.height() - down) }

/// Lets the window open in the middle of the monitor, with this size inside if there is room.
pub fn open_at(app: &impl ComponentHandle, monitor: &Monitor, width: i32, height: i32) {
    let ((across, down), room) = (around(monitor), room(monitor));
    let (width, height) = (width.min(room.0), height.min(room.1));
    let (left, top) = (monitor.work.left + (monitor.work.width() - width - across) / 2, monitor.work.top + (monitor.work.height() - height - down) / 2);
    app.window().set_position(PhysicalPosition::new(left, top));
    app.window().set_size(PhysicalSize::new(width as u32, height as u32));
}

/// For the window library, before it makes the window.
pub fn attributes(attributes: WindowAttributes) -> WindowAttributes {
    let attributes = attributes.with_class_name(CLASS);
    #[cfg(feature = "fake")]
    let attributes = crate::fake::attributes(attributes);
    attributes
}

/// The window as Windows knows it, as soon as there is one.
pub fn handle(app: &impl ComponentHandle) -> Option<HWND> {
    app.window().with_winit_window(|window| match window.window_handle().ok()?.as_raw() { RawWindowHandle::Win32(handle) => Some(HWND(handle.hwnd.get() as _)), _ => None })?
}

/// Gives the title bar the colours of the window. Windows 10 does not know how and keeps its own.
pub fn colour(window: HWND, ground: u32, ink: u32) {
    for (what, colour) in [(DWMWA_CAPTION_COLOR, ground), (DWMWA_TEXT_COLOR, ink)] {
        let [_, r, g, b] = colour.to_be_bytes();
        let colour = u32::from_be_bytes([0, b, g, r]);
        let _ = unsafe { DwmSetWindowAttribute(window, what, &colour as *const u32 as _, 4) };
    }
}

/// The colours of Windows itself, if somebody needs those with the strongest contrast.
pub fn contrast() -> Option<Look> {
    let mut wish = HIGHCONTRASTW { cbSize: size_of::<HIGHCONTRASTW>() as u32, ..Default::default() };
    unsafe { SystemParametersInfoW(SPI_GETHIGHCONTRAST, wish.cbSize, Some(&raw mut wish as _), Default::default()) }.ok()?;
    if wish.dwFlags & HCF_HIGHCONTRASTON != Default::default() { return Some(Look::plain(|what| { let [_, b, g, r] = unsafe { GetSysColor(SYS_COLOR_INDEX(what)) }.to_be_bytes(); u32::from_be_bytes([0, r, g, b]) })); }
    None
}

/// The icon of the program in the sizes this window needs at its scale; the window library gives it none.
pub fn icon(window: HWND) {
    unsafe {
        let (Ok(module), dpi) = (GetModuleHandleW(None), GetDpiForWindow(window)) else { return };
        for (kind, size) in [(ICON_SMALL, SM_CXSMICON), (ICON_BIG, SM_CXICON)] {
            let pixels = GetSystemMetricsForDpi(size, dpi);
            let Ok(icon) = LoadImageW(Some(module.into()), PCWSTR(1 as _), IMAGE_ICON, pixels, pixels, LR_DEFAULTCOLOR) else { continue };
            let old = SendMessageW(window, WM_SETICON, Some(WPARAM(kind as usize)), Some(LPARAM(icon.0 as isize)));
            if old.0 != 0 { let _ = DestroyIcon(HICON(old.0 as _)); }
        }
    }
}
