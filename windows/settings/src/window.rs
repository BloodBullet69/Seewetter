//! The window itself: brings the description in ui/ together with the settings, the lake and the desktop.
//!
//! Everything here happens on one thread. Whatever has to wait, for the disk, the network or another program, does so on threads
//! of their own, which only call [`wake`].

use crate::{
    background, conf::{self, *}, frame::{self, Monitor}, keep::{Change, Keeper, Told}, lake::Lake, look::Look as Colouring, opener, plan::*, say, search::{self, Wish}, small::{self, Zoom},
    spots::Caught, tray, weather::Weather, words::{Home, Words}, zone,
};
use slint::{ComponentHandle, Image, Model, ModelRc, Rgb8Pixel, Rgba8Pixel, SharedPixelBuffer, SharedString, Timer, TimerMode, VecModel, Weak, winit_030::WinitWindowAccessor};
use std::{cell::RefCell, env, path::Path, sync::{Arc, mpsc::{Receiver, Sender, channel}}, thread, time::{Duration, Instant}};
use windows::Win32::System::SystemInformation::GetTickCount64;

slint::include_modules!();

/// While something is moved, the desktop follows this often.
const FOLLOW: Duration = Duration::from_millis(100);
/// Changes of the same kind within this time are taken back together.
const ONE: Duration = Duration::from_millis(1500);
/// Whoever types gets an answer when they pause this long.
const TYPED: Duration = Duration::from_millis(350);
/// So long a start may take before it counts as failed.
const STARTS: Duration = Duration::from_secs(8);
/// Sizes of the writing as long as there is none, in scene pixels.
const USUAL: [(i32, i32); 2] = [(52, 51), (153, 58)];
/// The rows get no wider than this, in units of the window.
const WIDE: f32 = 640.;
/// How near a line has to be to catch, and how far a key moves something: usually, and with Shift.
const REACH: f32 = 6.;
const KEY: (i32, i32) = (2, 16);

/// What a change is about; see [`ONE`].
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum About { Spot(usize), Place, Hours, Degrees, Clock, Animals, Games, Autostart, Language, Reset }

thread_local! { static WINDOW: RefCell<Option<Window>> = const { RefCell::new(None) }; }

/// Does something with the window, unless it is just doing something else that has led here: then it returns false.
fn with(act: impl FnOnce(&mut Window)) -> bool {
    WINDOW.with(|window| { let Ok(mut window) = window.try_borrow_mut() else { return false }; if let Some(window) = &mut *window { act(window); } true })
}

/// The next picture is due. That must never get lost, as each one sees to the one after it.
fn beat() { if !with(Window::tick) { Timer::single_shot(Duration::from_millis(STEP as u64 / 4), beat); } }

/// Another thread has something to tell.
fn wake() { let _ = slint::invoke_from_event_loop(|| { with(Window::hear); }); }

/// Shows the window until it is closed.
pub fn run() -> Result<(), slint::PlatformError> {
    slint::BackendSelector::new().backend_name("winit".into()).renderer_name("software".into()).with_winit_window_attributes_hook(frame::attributes).select()?;
    let app = Settings::new()?;
    let window = Window::new(&app);
    WINDOW.set(Some(window));
    connect(&app);
    with(|window| window.open());
    app.show()?;
    with(|window| window.shown());
    #[cfg(feature = "fake")]
    let _script = crate::fake::play(&app);
    let done = slint::run_event_loop();
    let _ = app.hide();
    // Writes what is still on its way.
    drop(WINDOW.take());
    done
}

/// Passes on what somebody does.
fn connect(app: &Settings) {
    app.on_measured(|| { with(Window::measure); });
    app.on_hold(|what| { with(|w| w.hold(what as usize)); });
    app.on_drag(|what, x, y| { with(|w| w.drag(what as usize, x, y)); });
    app.on_drop(|what| { with(|w| w.let_go(what as usize)); });
    app.on_cancel(|what| { with(|w| w.cancel(what as usize)); });
    app.on_step(|what, x, y, far| { with(|w| w.step(what as usize, (x, y), far)); });
    app.on_act(|| { with(Window::act); });
    app.on_search(|text| { with(|w| w.search(&text)); });
    app.on_leave_search(|| { with(Window::leave_search); });
    app.on_take(|index| { with(|w| w.take(index as usize)); });
    app.on_set_hours(|index| { with(|w| { let strip = w.strips()[index.clamp(0, w.strips().len() as i32 - 1) as usize]; w.change(About::Hours, move |c| c.strip = strip); }); });
    app.on_set_degrees(|index| { with(|w| w.change(About::Degrees, move |c| c.degrees = if index == 1 { Degrees::Fahrenheit } else { Degrees::Celsius })); });
    app.on_set_clock(|index| { with(|w| w.change(About::Clock, move |c| c.clock = if index == 1 { Clock::Half } else { Clock::Full })); });
    app.on_set_animals(|value| { with(|w| w.change(About::Animals, move |c| c.animals = value.clamp(0, 100) as u8)); });
    app.on_set_games(|on| { with(|w| w.change(About::Games, move |c| c.pause_games = on)); });
    app.on_set_autostart(|on| { with(|w| w.change(About::Autostart, move |c| c.autostart = on)); });
    app.on_open_autostart(|| visit("ms-settings:startupapps"));
    app.on_set_language(|index| { with(|w| w.change(About::Language, move |c| c.language = if index <= 0 { "auto" } else { say::NAMES[(index as usize - 1).min(say::NAMES.len() - 1)].0 }.into())); });
    app.on_undo(|| { with(Window::undo); });
    app.on_reset(|| { with(|w| w.change(About::Reset, reset)); });
    app.on_open(|what| {
        if what != "licences" { return visit(&what); }
        if let Ok(file) = env::current_exe().map(|program| program.with_file_name("licenses.txt")) { visit(&file.to_string_lossy()); }
    });
}

/// Opens a page or a file as if by a double click.
fn visit(what: &str) { if let Some(mut command) = opener::editor(Path::new(what)) { let _ = command.spawn(); } }

/// What this window changes, from one to the other. The rest belongs to others.
fn copy(from: &Conf, to: &mut Conf) {
    (to.place, to.language, to.degrees, to.clock, to.animals) = (from.place.clone(), from.language.clone(), from.degrees, from.clock, from.animals);
    (to.temperature, to.hours, to.strip, to.pause_games, to.autostart) = (from.temperature, from.hours, from.strip, from.pause_games, from.autostart);
}

/// Everything as it came, but for what says who and where somebody is and what the computer does when it starts.
fn reset(conf: &mut Conf) {
    let mut usual = Conf::default();
    (usual.place, usual.language, usual.autostart) = (conf.place.clone(), conf.language.clone(), conf.autostart);
    copy(&usual, conf);
}

/// A block that somebody holds with the mouse.
struct Held { what: usize, before: Conf, moved: bool }

struct Window {
    app: Weak<Settings>,
    conf: Conf,
    home: Home,
    keeper: Keeper,
    /// How the settings were before each change.
    past: Vec<Conf>,
    last: Option<(About, Instant)>,

    lake: Option<Lake>,
    /// What the lake has been told of the settings.
    told: String,
    /// The weather of a new place is on its way since then.
    waits: Option<Instant>,
    weather: Weather,
    main: Monitor,
    fit: Fit,
    ground: Ground,
    zoom: Zoom,
    /// Height of everything below the picture, in units of the window.
    rest: f32,
    palette: Palette,
    /// The writing as the lake wants it: temperature, hours.
    blocks: [Option<Block>; 2],
    /// Which of them there is a picture of in the window.
    fresh: [bool; 2],
    calm: Vec<Area>,
    asked: Option<i64>,
    untidy: u32,
    /// The clock the lake moves by: this much ahead of the one that counts since the computer was started.
    ahead: i64,
    colours: Option<Colouring>,
    /// The colours and the scale that title bar and icon are made for.
    finished: Option<(Colouring, f32)>,

    held: Option<Held>,
    /// When the desktop was last told of a movement, and whether it knows the present place.
    followed: Option<Instant>,
    known: bool,

    runs: bool,
    starting: Option<Instant>,
    /// Somebody waits for the end of the lake.
    ending: bool,
    /// What was last wanted about starting with Windows.
    autostart: bool,
    /// The language the window has been told everything in.
    spoken: &'static str,
    /// The settings can be written; the lake could be started.
    written: bool,
    started: bool,

    found: Vec<Place>,
    /// Number of the last search: answers to older ones come too late.
    asks: u32,
    answers: (Sender<Answer>, Receiver<Answer>),
    typed: Timer,
    clock: Timer,
    ticks: u32,
}

enum Answer { Found(u32, std::io::Result<Vec<Place>>), Ended }

impl Window {
    fn new(app: &Settings) -> Window {
        let settings = conf::Settings::open();
        let conf = settings.now.clone();
        let autostart = conf.autostart;
        let main = Monitor::main().unwrap_or(Monitor { whole: Area { right: 1920, bottom: 1080, ..Area::default() }, work: Area { right: 1920, bottom: 1032, ..Area::default() }, scale: 1. });
        let fit = fit(main.whole.width(), main.whole.height());
        let lake = env::current_exe().ok().and_then(|program| Lake::open(&program.with_file_name("lake.dll")));
        let mut window = Window {
            app: app.as_weak(), conf, home: Home::read(), keeper: Keeper::new(settings, wake), past: vec![], last: None,
            lake, told: String::new(), waits: None, weather: Weather::new(), main, fit, ground: ground(&fit, main.whole, main.work), zoom: Zoom(1.), rest: 0., palette: [0x0a1530, 0x24406f, 0x6f86b0, 0xf0e0b0, 0xffffff],
            blocks: [None, None], fresh: [false; 2], calm: vec![], asked: None, untidy: 0, ahead: conf::now() - unsafe { GetTickCount64() } as i64, colours: None, finished: None,
            held: None, followed: None, known: true, runs: tray::runs(), starting: None, ending: false, autostart, spoken: "", written: true, started: true,
            found: vec![], asks: 0, answers: channel(), typed: Timer::default(), clock: Timer::default(), ticks: 0,
        };
        window.apply();
        window
    }

    fn words(&self) -> &'static Words { self.home.words(&self.conf) }

    // ---- The window ----

    /// Finds place and size for the window, before there is one.
    fn open(&mut self) {
        let Some(app) = self.app.upgrade() else { return };
        let here = Monitor::here().unwrap_or(self.main);
        let scale = here.scale;
        let scene = (self.ground.width, self.ground.height);
        app.set_lake_height(0);
        self.rest = app.get_usual_height();
        // As large as the picture can be without making the window more than a small one.
        self.zoom = Zoom::fit(scene, (690. * scale, (400. * scale).min(self.above(frame::room(&here).1 as f32, scale))));
        let picture = (self.zoom.of(scene.0), self.zoom.of(scene.1));
        frame::open_at(&app, &here, picture.0.max((500. * scale) as i32), picture.1 + (self.rest * scale).ceil() as i32);
        self.draw_all(scale);
    }

    /// The height that is left for the picture, so that everything else can be seen at once. In the lowest windows it still gets its
    /// share, and the rest is to be scrolled.
    fn above(&self, height: f32, scale: f32) -> f32 { (height - (self.rest * scale).ceil()).max(height * 0.36) }

    fn shown(&mut self) {
        self.measure();
        // Without a place there is no weather, so this comes first.
        if self.conf.place.is_none() && let Some(app) = self.app.upgrade() { app.invoke_ask_place(); }
        self.tick();
    }

    /// Title bar and icon, as soon as there is a window for them.
    fn finish(&mut self) {
        let Some(window) = self.app.upgrade().and_then(|app| frame::handle(&app)) else { return };
        let Some(look) = self.colours else { return };
        let scale = self.scale();
        if self.finished == Some((look, scale)) { return; }
        if self.finished.is_none_or(|(_, before)| before != scale) { frame::icon(window); }
        frame::colour(window, look.ground, look.ink);
        self.finished = Some((look, scale));
    }

    fn scale(&self) -> f32 { self.app.upgrade().map_or(1., |app| app.window().scale_factor()) }

    /// Makes the picture as large as the window allows.
    fn measure(&mut self) {
        let Some(app) = self.app.upgrade() else { return };
        let (size, scale) = (app.window().size(), app.window().scale_factor());
        if size.width == 0 { return; }
        let zoom = Zoom::fit((self.ground.width, self.ground.height), (size.width as f32, self.above(size.height as f32, scale)));
        self.zoom = zoom;
        app.set_side(((size.width as f32 / scale - WIDE) / 2.).max(20.).floor());
        self.draw_all(scale);
    }

    /// Every picture anew, for this scale.
    fn draw_all(&mut self, scale: f32) {
        let Some(app) = self.app.upgrade() else { return };
        self.fresh = [false; 2];
        let (dot, far) = ((2. * scale).round().max(1.) as u32, (6. * scale).round().max(3.) as u32);
        let mut dots = SharedPixelBuffer::<Rgba8Pixel>::new(4096, dot);
        for (i, pixel) in dots.make_mut_slice().iter_mut().enumerate() { if i as u32 % 4096 % far < dot { *pixel = Rgba8Pixel::new(255, 255, 255, 255); } }
        app.global::<Look>().set_dots(Image::from_rgba8_premultiplied(dots));
        app.set_undo_sign(sign(&ARROW, 0xffffff, None));
        self.dress();
        self.show_lake();
        self.show_pieces();
    }

    /// Once for every picture of the lake.
    fn tick(&mut self) {
        let now = conf::now();
        let next = moment(now) + STEP;
        self.clock.start(TimerMode::SingleShot, Duration::from_millis((next - now).clamp(10, 2 * STEP) as u64), beat);
        self.hear();
        // Once a second is enough, but for whoever has just pressed the button.
        self.ticks += 1;
        if self.ticks % 5 == 0 || self.starting.is_some() || self.waits.is_some() { self.look_around(); }
        let small = self.app.upgrade().is_none_or(|app| app.window().is_minimized());
        if !small { self.picture(); }
        if self.held.is_some() { self.follow(false); }
        self.dress();
        self.finish();
    }

    /// Now and then: whether the lake on the desktop runs, whether there is new weather, and whether the screens are still the same.
    fn look_around(&mut self) {
        let runs = tray::runs();
        if runs != self.runs || self.starting.is_some_and(|then| runs || then.elapsed() > STARTS) {
            if self.starting.is_some() && !runs { self.started = false; }
            if runs { self.started = true; }
            (self.runs, self.starting) = (runs, None);
            self.state();
        }
        self.look_for_weather();
        if let Some(main) = Monitor::main() && main != self.main {
            self.main = main;
            self.fit = fit(main.whole.width(), main.whole.height());
            self.ground = ground(&self.fit, main.whole, main.work);
            self.measure();
        }
    }

    /// Other threads have finished something.
    fn hear(&mut self) {
        while let Ok(told) = self.keeper.told.try_recv() {
            match told {
                Told::Other(mut conf) => {
                    // What is being moved stays in the hand.
                    if self.held.is_some() { (conf.temperature, conf.hours) = (self.conf.temperature, self.conf.hours); }
                    self.conf = *conf;
                    self.apply();
                }
                Told::Written(good) => { self.written = good; self.state(); }
            }
        }
        while let Ok(answer) = self.answers.1.try_recv() {
            match answer {
                Answer::Found(number, places) if number == self.asks => self.show_found(places),
                Answer::Found(..) => {}
                Answer::Ended => { self.ending = false; self.runs = tray::runs(); self.state(); }
            }
        }
    }

    // ---- The lake in small ----

    /// Draws the present picture, as the player does it.
    fn picture(&mut self) {
        let now = conf::now();
        if self.asked != Some(now / MINUTE) { self.write(now); }
        let Some(lake) = &self.lake else { return };
        let changed = lake.draw(moment(now), moment(unsafe { GetTickCount64() } as i64 + self.ahead));
        let palette = lake.palette();
        self.untidy += 1;
        if self.untidy >= TIDY { lake.collect(); self.untidy = 0; }
        if palette != self.palette { self.palette = palette; self.fresh = [false; 2]; self.show_pieces(); }
        if changed == Some(true) { self.show_lake(); }
    }

    /// Asks the lake for the writing.
    fn write(&mut self, now: i64) {
        self.asked = Some(now / MINUTE);
        // Hours in the sky look different, and the lake learns only from the first answer where they are.
        for _ in 0..2 {
            let Some(blocks) = self.lake.as_ref().and_then(|lake| lake.blocks(now)) else { break };
            self.untidy = TIDY;
            self.blocks = [0, 1].map(|what| blocks.iter().find(|b| b.0 == what).map(|b| b.1.clone()));
            self.fresh = [false; 2];
            if !self.keep_calm() { break; }
        }
        self.show_pieces();
    }

    /// Tells the lake where the writing stands. Returns whether that is somewhere else now.
    fn keep_calm(&mut self) -> bool {
        let calm: Vec<Area> = [0, 1].into_iter().filter(|what| self.blocks[*what].is_some()).map(|what| {
            let ((x, y), (width, height)) = (self.corner(what), self.size(what));
            let (left, top) = (self.fit.left + x, self.fit.top + y);
            Area { left, top, right: left + width, bottom: top + height }
        }).collect();
        let moved = calm != self.calm;
        if moved { if let Some(lake) = &self.lake { lake.calm(&calm); } self.calm = calm; }
        moved
    }

    fn show_lake(&self) {
        let Some(app) = self.app.upgrade() else { return };
        let (width, height) = (self.zoom.of(self.fit.width), self.zoom.of(self.fit.height));
        let mut buffer = SharedPixelBuffer::<Rgb8Pixel>::new(width as u32, height as u32);
        let night = vec![0; (LAKE_WIDTH * LAKE_HEIGHT) as usize];
        let levels = self.lake.as_ref().map_or(&night[..], Lake::levels);
        small::picture(levels, &self.palette, &self.fit, &self.ground, self.zoom, buffer.make_mut_bytes().as_chunks_mut().0);
        app.set_lake(Image::from_rgb8(buffer));
        app.set_lake_width(width);
        app.set_lake_height(height);
    }

    fn spot(&self, what: usize) -> Spot { if what == 0 { self.conf.temperature } else { self.conf.hours } }

    fn size(&self, what: usize) -> (i32, i32) { self.blocks[what].as_ref().map_or(USUAL[what], |b| (b.width, b.height)) }

    /// Where the player puts it.
    fn corner(&self, what: usize) -> (i32, i32) { self.spot(what).corner(&self.ground, self.size(what)) }

    fn area(&self, what: usize) -> Area {
        let ((left, top), (width, height)) = (self.corner(what), self.size(what));
        Area { left, top, right: left + width, bottom: top + height }
    }

    fn there(&self, what: usize) -> bool { self.lake.is_some() && (what == 0 || self.conf.strip != Strip::Off) }

    fn edge(&self) -> i32 { (small::EDGE * self.scale()).round() as i32 }

    /// Puts the writing into the picture, and makes pictures of it where they are out of date.
    fn show_pieces(&mut self) {
        let Some(app) = self.app.upgrade() else { return };
        let (edge, language, thick) = (self.edge(), self.words().code, self.scale().round().max(1.) as i32);
        for what in 0..2 {
            let old = if what == 0 { app.get_temperature() } else { app.get_strip() };
            let ((x, y), size) = (self.corner(what), self.size(what));
            let (width, height) = (self.zoom.of(size.0) + 2 * edge, self.zoom.of(size.1) + 2 * edge);
            let name = if what == 0 { app.get_say().temperature } else { app.get_say().strip };
            let anchor = Spot::at((x, y), &self.ground, size).anchor as usize;
            let mut piece = Piece { there: self.there(what), name, spot: say::spot(language, anchor).into(), x: self.zoom.of(x) - edge, y: self.zoom.of(y) - edge, width, height, ..old.clone() };
            if !self.fresh[what] {
                self.fresh[what] = true;
                let image = |pixels: &[[u8; 4]]| Image::from_rgba8_premultiplied(SharedPixelBuffer::<Rgba8Pixel>::clone_from_slice(pixels.as_flattened(), width as u32, height as u32));
                let writing = self.blocks[what].as_ref().and_then(|block| small::writing(block, &self.palette, self.zoom, edge));
                piece.written = writing.is_some();
                piece.writing = writing.map(|w| image(&w.2)).unwrap_or_default();
                piece.dashed = image(&small::frame((width, height), thick, &self.palette, false));
                piece.closed = image(&small::frame((width, height), thick, &self.palette, true));
            }
            if piece != old { if what == 0 { app.set_temperature(piece) } else { app.set_strip(piece) } }
        }
    }

    /// Takes the colours of the lake, if they are other ones now.
    fn dress(&mut self) {
        let Some(app) = self.app.upgrade() else { return };
        let [a, b, c, d, _] = self.palette;
        let look = frame::contrast().unwrap_or_else(|| Colouring::of([a, b, c, d], app.get_dark()));
        if self.colours == Some(look) { return; }
        self.colours = Some(look);
        let c = |colour: u32| slint::Color::from_argb_encoded(0xff000000 | colour);
        app.global::<Look>().set_now(Colours {
            ground: c(look.ground), panel: c(look.panel), field: c(look.field), ink: c(look.ink), soft: c(look.soft), glow: c(look.glow), on_glow: c(look.on_glow), edge: c(look.edge), dots: c(look.dots),
        });
        app.set_shore(c(a));
        app.set_hand(sign(&HAND, d, Some(a)));
    }

    // ---- Moving the writing ----

    fn hold(&mut self, what: usize) { self.held = Some(Held { what, before: self.conf.clone(), moved: false }); }

    /// The pointer wants the corner of the picture of the block to be there.
    fn drag(&mut self, what: usize, x: i32, y: i32) {
        if self.held.as_ref().is_none_or(|held| held.what != what) { return; }
        let (edge, reach) = (self.edge(), self.zoom.back(REACH * self.scale()).max(1));
        let size = self.size(what);
        let mut caught = self.ground.catch((self.zoom.back((x + edge) as f32), self.zoom.back((y + edge) as f32)), size, reach);
        let other = 1 - what;
        if self.there(other) {
            match self.ground.beside(caught.at, size, self.area(other), (0, 0)) {
                Some(at) if at == caught.at => {}
                Some(at) => caught = Caught { at, column: caught.column.filter(|_| at.0 == caught.at.0), row: caught.row.filter(|_| at.1 == caught.at.1) },
                None => return,
            }
        }
        if caught.at == self.corner(what) && !self.held.as_ref().is_some_and(|held| held.moved) { return; }
        if let Some(held) = &mut self.held { held.moved = true; }
        self.lines(Some(caught));
        self.put(what, caught.at);
        self.follow(false);
    }

    fn put(&mut self, what: usize, at: (i32, i32)) {
        let spot = Spot::at(at, &self.ground, self.size(what));
        if spot == self.spot(what) { return; }
        if what == 0 { self.conf.temperature = spot } else { self.conf.hours = spot }
        self.known = false;
        if self.keep_calm() && what == 1 { self.asked = None; }
        self.show_pieces();
    }

    /// Shows what the block has caught on.
    fn lines(&self, caught: Option<Caught>) {
        let Some(app) = self.app.upgrade() else { return };
        let at = |line: Option<i32>| line.map_or(-1, |line| self.zoom.of(line));
        app.set_line_down(at(caught.and_then(|c| c.column)));
        app.set_line_across(at(caught.and_then(|c| c.row)));
    }

    /// Lets the desktop follow, but not at every little movement.
    fn follow(&mut self, last: bool) {
        if self.known || !last && self.followed.is_some_and(|then| then.elapsed() < FOLLOW) { return; }
        (self.known, self.followed) = (true, Some(Instant::now()));
        let (temperature, hours) = (self.conf.temperature, self.conf.hours);
        self.keeper.change(Arc::new(move |conf| (conf.temperature, conf.hours) = (temperature, hours)));
    }

    fn let_go(&mut self, what: usize) {
        let Some(held) = self.held.take() else { return };
        self.lines(None);
        if held.what != what || !held.moved { return; }
        self.follow(true);
        self.remember(About::Spot(what), held.before, true);
        self.buttons();
    }

    fn cancel(&mut self, _: usize) {
        let Some(held) = self.held.take() else { return };
        self.lines(None);
        (self.conf.temperature, self.conf.hours, self.known) = (held.before.temperature, held.before.hours, false);
        self.follow(true);
        self.keep_calm();
        self.show_pieces();
    }

    fn step(&mut self, what: usize, way: (i32, i32), far: bool) {
        let (size, from, by) = (self.size(what), self.corner(what), if far { KEY.1 } else { KEY.0 });
        let caught = self.ground.step(from, size, (way.0 * by, way.1 * by));
        let other = 1 - what;
        let to = if self.there(other) { self.ground.beside(caught.at, size, self.area(other), way) } else { Some(caught.at) };
        let Some(to) = to.filter(|to| *to != from) else { return };
        let before = self.conf.clone();
        self.put(what, to);
        self.follow(true);
        self.remember(About::Spot(what), before, false);
        self.buttons();
    }

    // ---- Changing the settings ----

    fn change(&mut self, about: About, change: impl Fn(&mut Conf) + Send + Sync + 'static) {
        let before = self.conf.clone();
        change(&mut self.conf);
        if self.conf == before { return; }
        // Only sliding is one long change; two clicks are two.
        self.remember(about, before, about != About::Animals);
        self.keep(Arc::new(change));
    }

    fn keep(&mut self, change: Change) {
        self.keeper.change(change);
        self.apply();
    }

    fn remember(&mut self, about: About, before: Conf, alone: bool) {
        let goes_on = !alone && self.last.is_some_and(|(last, when)| last == about && when.elapsed() < ONE);
        if !goes_on { self.past.push(before); }
        self.last = (!alone).then(|| (about, Instant::now()));
    }

    fn undo(&mut self) {
        if self.held.is_some() { return; }
        let Some(before) = self.past.pop() else { return };
        self.last = None;
        copy(&before, &mut self.conf);
        self.keep(Arc::new(move |conf| copy(&before, conf)));
    }

    /// Makes the settings hold in this window, whatever of them has changed.
    fn apply(&mut self) {
        let address = self.conf.place.as_ref().and_then(|place| self.lake.as_ref()?.address(place.latitude, place.longitude));
        if self.weather.turn_to(address) { self.waits = Some(Instant::now()); }
        self.look_for_weather();
        self.asked = None;
        // While the lake runs it does this itself.
        if self.conf.autostart != self.autostart && !tray::runs() { let _ = background::set_autostart(self.conf.autostart); }
        self.autostart = self.conf.autostart;
        self.keep_calm();
        self.show();
        self.look_around();
        self.picture();
    }

    /// Gives the lake new weather. Another place comes together with its weather, as on the desktop: better the old place for a moment
    /// than the wrong weather.
    fn look_for_weather(&mut self) {
        let answer = self.weather.look(self.runs);
        let Some(lake) = &self.lake else { return };
        let first = self.told.is_empty();
        let over = answer.is_some() || first || self.conf.place.is_none() || self.waits.is_none_or(|since| since.elapsed() > ARRIVAL);
        if !over { return; }
        let told = self.home.settle(&self.conf);
        if told != self.told { lake.settings(&told); self.told = told; self.asked = None; self.untidy = TIDY; }
        // Nothing of the old place may remain, or its sky would change slowly into the new one.
        if self.waits.take().is_some() { lake.forecast("", 0, &[zone::here()]); self.asked = None; }
        if let Some(answer) = answer { lake.forecast(&answer.text, answer.fetched, &answer.offsets); self.asked = None; }
    }

    /// Shows all values.
    fn show(&mut self) {
        let Some(app) = self.app.upgrade() else { return };
        let (conf, l) = (&self.conf, self.words().code);
        let list = |all: Vec<&'static str>| ModelRc::new(VecModel::from(all.into_iter().map(SharedString::from).collect::<Vec<_>>()));
        if self.spoken != l {
            self.spoken = l;
            app.set_say(say::say(l));
            app.set_language_names(list(say::languages(l)));
            app.set_clock_names(list(say::clocks(l).into()));
            app.set_degree_names(list(vec!["°C", "°F"]));
            app.set_hour_names(list(say::hours(l, conf.strip == Strip::Day)));
            app.set_broken(if self.lake.is_some() { "" } else { self.words().broken }.into());
        }
        let strips = self.strips();
        if app.get_hour_names().row_count() != strips.len() { app.set_hour_names(list(say::hours(l, conf.strip == Strip::Day))); }
        app.set_hours(strips.iter().position(|strip| *strip == conf.strip).unwrap_or(0) as i32);
        // Whatever is left open is shown as it is on this computer.
        let settled = self.home.settle(conf);
        let settled = |key: &str| settled.lines().find_map(|line| line.strip_prefix(key)?.strip_prefix(" = ")).unwrap_or_default();
        app.set_degrees((settled("degrees") == "fahrenheit") as i32);
        app.set_clock((settled("clock") == "12") as i32);
        app.set_animals(conf.animals as i32);
        app.set_animals_told(say::animals(l, conf.animals).into());
        app.set_games(conf.pause_games);
        app.set_autostart(conf.autostart);
        app.set_autostart_blocked(conf.autostart && background::autostart_blocked());
        app.set_language(say::NAMES.iter().position(|(code, _)| conf.language.split(['-', '_']).next().is_some_and(|wish| wish.eq_ignore_ascii_case(code))).map_or(0, |i| i as i32 + 1));
        let (name, region) = conf.place.as_ref().map_or(("", ""), |place| (&place.name, &place.region));
        app.set_region(region.into());
        if app.get_place() != name { app.set_place(name.into()); }
        self.fresh = [false; 2];
        self.show_pieces();
        self.buttons();
        self.state();
    }

    /// The strips that can be chosen, in the order of [`say::hours`].
    fn strips(&self) -> &'static [Strip] { if self.conf.strip == Strip::Day { &[Strip::Twelve, Strip::Twenty, Strip::Day, Strip::Off] } else { &[Strip::Twelve, Strip::Twenty, Strip::Off] } }

    fn buttons(&self) {
        let Some(app) = self.app.upgrade() else { return };
        let mut usual = self.conf.clone();
        reset(&mut usual);
        app.set_can_undo(!self.past.is_empty());
        app.set_can_reset(usual != self.conf);
    }

    // ---- The lake on the desktop ----

    fn state(&self) {
        let Some(app) = self.app.upgrade() else { return };
        let l = self.words().code;
        let (state, act) = match (self.runs, self.conf.paused) {
            (true, false) => say::runs(l),
            (true, true) => (say::rests(l), ""),
            (false, _) => say::ended(l),
        };
        // The word of the menu, without the sign for its key.
        let act = if act.is_empty() { self.words().menu().resume.replace('&', "") } else { act.into() };
        app.set_state(state.into());
        app.set_state_act(act.into());
        app.set_runs(self.runs && !self.conf.paused);
        app.set_state_can(self.starting.is_none() && !self.ending && self.lake.is_some());
        app.set_trouble(if !self.written { self.words().unwritten } else if !self.started { say::no_start(l) } else { "" }.into());
    }

    fn act(&mut self) {
        if self.runs && self.conf.paused {
            self.conf.paused = false;
            return self.keep(Arc::new(|conf| conf.paused = false));
        }
        if self.runs {
            self.ending = true;
            let tell = self.answers.0.clone();
            thread::spawn(move || { tray::quit(); let _ = tell.send(Answer::Ended); wake(); });
        } else {
            self.started = background::start().is_ok();
            self.starting = self.started.then(Instant::now);
        }
        self.state();
    }

    // ---- The place ----

    /// Somebody types.
    fn search(&mut self, text: &str) {
        self.asks += 1;
        let (number, text, l) = (self.asks, text.to_string(), self.words().code);
        match search::wish(&text) {
            Wish::Nothing => { self.typed.stop(); self.show_note("", vec![]); }
            Wish::Number => { self.typed.stop(); self.show_note(say::no_numbers(l), vec![]); }
            Wish::Search => {
                let tell = self.answers.0.clone();
                self.typed.start(TimerMode::SingleShot, TYPED, move || {
                    let (tell, text) = (tell.clone(), text.clone());
                    thread::spawn(move || { let _ = tell.send(Answer::Found(number, search::find(&text, l))); wake(); });
                });
            }
        }
    }

    fn show_found(&mut self, places: std::io::Result<Vec<Place>>) {
        match places {
            Ok(places) if places.is_empty() => self.show_note(self.words().unknown, places),
            Ok(places) => self.show_note("", places),
            Err(_) => self.show_note(self.words().offline, vec![]),
        }
    }

    fn show_note(&mut self, note: &str, found: Vec<Place>) {
        let Some(app) = self.app.upgrade() else { return };
        app.set_search_note(note.into());
        app.set_found_told(say::found(self.words().code, found.len()).into());
        app.set_found(ModelRc::new(VecModel::from(found.iter().map(|place| Found { name: place.name.as_str().into(), region: place.region.as_str().into() }).collect::<Vec<_>>())));
        self.found = found;
    }

    /// The keyboard has left the field. If it was for another window, everything stays for when somebody comes back.
    fn leave_search(&mut self) {
        let Some(app) = self.app.upgrade() else { return };
        if app.window().with_winit_window(|window| window.has_focus()) == Some(false) { return; }
        self.end_search();
        app.invoke_show_place(app.get_place());
    }

    fn end_search(&mut self) {
        self.asks += 1;
        self.typed.stop();
        self.show_note("", vec![]);
    }

    fn take(&mut self, index: usize) {
        let Some(place) = self.found.get(index).cloned() else { return };
        self.end_search();
        if let Some(app) = self.app.upgrade() { app.invoke_show_place(place.name.as_str().into()); }
        self.change(About::Place, move |conf| conf.place = Some(place.clone()));
    }
}

/// Two signs of the app in their pixels: taking something back, and a hand.
const ARROW: [&str; 9] = ["...#.......", "..##.......", ".#######...", "##########.", ".#######.##", "..##.....##", "...#.....##", "........##.", ".....####.."];
const HAND: [&str; 11] = ["...##......", "...##......", "...##......", "...####....", "...######..", "#..#######.", "##.#######.", ".#########.", "..########.", "...######..", "...######.."];

/// Such a sign in one colour, with an `edge` around it if it has to be seen on a picture.
fn sign<const N: usize>(rows: &[&str; N], ink: u32, edge: Option<u32>) -> Image {
    let (wide, high) = (rows[0].len() as i32, N as i32);
    let there = |x: i32, y: i32| (0..wide).contains(&x) && (0..high).contains(&y) && rows[y as usize].as_bytes()[x as usize] == b'#';
    let more = edge.is_some() as i32;
    let mut buffer = SharedPixelBuffer::<Rgba8Pixel>::new((wide + 2 * more) as u32, (high + 2 * more) as u32);
    for (i, pixel) in buffer.make_mut_slice().iter_mut().enumerate() {
        let (x, y) = (i as i32 % (wide + 2 * more) - more, i as i32 / (wide + 2 * more) - more);
        let beside = [(1, 0), (-1, 0), (0, 1), (0, -1)].iter().any(|(a, b)| there(x + a, y + b));
        let colour = if there(x, y) { Some(ink) } else { edge.filter(|_| beside) };
        if let Some([_, r, g, b]) = colour.map(u32::to_be_bytes) { *pixel = Rgba8Pixel::new(r, g, b, 255); }
    }
    Image::from_rgba8_premultiplied(buffer)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn conf(text: &str) -> Conf { Conf::read(text) }

    #[test]
    fn taking_back_touches_only_what_this_window_changes() {
        let mut now = conf("[lake]\nanimals = 90\n[words]\nwind = m/s\n[pause]\nnow = yes\nto save battery = no");
        copy(&conf("[lake]\nanimals = 10\n[words]\nwind = mph"), &mut now);
        assert!(now.animals == 10 && now.paused && now.wind == WindUnit::Ms && !now.pause_battery);
    }

    #[test]
    fn reset_keeps_who_and_where_somebody_is() {
        let who = "[place]\nname = Ulm\nlatitude = 48.4\nlongitude = 10\n[words]\nlanguage = pl\n[windows]\nstart with windows = yes\n";
        let mut other = conf(&format!("{who}[lake]\nanimals = 3\nhours = off\n[spots]\ntemperature = left 1 1"));
        reset(&mut other);
        assert_eq!(other, conf(who));
    }
}
