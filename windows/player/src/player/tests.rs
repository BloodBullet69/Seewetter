//! Tests of [`super`] with a pretended lake on a pretended desktop, which nobody sees.

use super::*;
use crate::{desk::tests::explorer, lake::tests::{ASKED, DRAWS, WRITING, pretended, written}, sight::Why::*};
use std::{env, fs, path::PathBuf};

const FIRST: Area = Area { left: 0, top: 0, right: 100, bottom: 100 };
const SECOND: Area = Area { left: 100, ..FIRST };

fn view(screen: Area, why: Why) -> View { View { screen, work: screen, share: 0.5, why } }

#[test]
fn knows_when_to_move() {
    let pace = |first, second, paused| pace(&[view(FIRST, first), view(SECOND, second)], &[FIRST], paused);
    assert_eq!(pace(Seen, Covered, false), (Pace::Moves, true));
    assert_eq!(pace(Seen, Covered, true), (Pace::Still, true));
    // Resting, but with fresh weather for when the windows go.
    assert_eq!(pace(Covered, Covered, false), (Pace::Rests, true));
    assert_eq!(pace(Covered, Covered, true), (Pace::Rests, true));
    // There is no lake on the second screen, or on none.
    assert_eq!(pace(Covered, Seen, false), (Pace::Rests, true));
    assert_eq!(super::pace(&[view(FIRST, Seen)], &[], false), (Pace::Rests, false));
    assert_eq!(pace(Saver, Saver, false), (Pace::Rests, true));
    assert_eq!(pace(Remote, Remote, false), (Pace::Still, true));
    for why in [Locked, DisplayOff, Asleep, FullScreen] { assert_eq!(pace(why, why, false), (Pace::Nothing, false)); }
    assert_eq!(super::pace(&[], &[FIRST], false), (Pace::Nothing, false));
}

#[test]
fn an_even_step_whatever_the_timer_does() {
    assert_eq!([0, 99, 100, 199, 200, 299, 300].map(moment), [0, 0, 200, 200, 200, 200, 400]);
    // Timers up to 16 ms late, drawing takes 3 ms: every step has its picture, and none has two.
    let (mut now, mut last) = (1_000_050, None);
    for i in 0..10_000 {
        let at = moment(now);
        assert!(last.is_none_or(|last| at == last + STEP), "{i}: {last:?} {at}");
        last = Some(at);
        now += 3;
        now += until(moment(now) + STEP, now, STEP) as i64 + i * 7 % 17;
    }
    // The computer was busy: only one picture, for now, and then on as before.
    now += 5000;
    assert!(now - moment(now) <= STEP / 2 && until(moment(now) + STEP, now, STEP) <= 300);
    // Clocks that have been set.
    assert_eq!((until(1000, 5_000_000, STEP), until(5_000_000, 1000, STEP)), (USER_TIMER_MINIMUM, 300));
}

#[test]
fn moves_on_while_somebody_sets_the_clock() {
    let mut steady = Steady::default();
    let (mut now, mut runs, mut last) = (1_000_000_050, 77, None);
    for i in 0..5000 {
        // Set forth and back, and all the time a little too fast.
        now += match i { 1000 => 3_600_000, 2000 => -90_000, 3000 => 7_130, _ => 0 } + i % 2;
        let at = steady.at(now, runs);
        assert!(last.is_none_or(|last: i64| (at - last - STEP).abs() <= STEP), "{i}: {last:?} {at}");
        last = Some(at);
        now += STEP;
        runs += STEP;
    }
    // After an hour of sleep both have gone on.
    let before = steady.at(now, runs);
    assert_eq!(steady.at(now + 3_600_000, runs + 3_600_000), before + 3_600_000);
}

/// A lake with settings of its own in `folder`.
struct Stage { player: Player, folder: PathBuf, _explorer: crate::desk::tests::Explorer }

impl Stage {
    fn new(test: &str) -> Stage {
        let _explorer = explorer();
        let folder = env::temp_dir().join(format!("seewetter-player-{test}-{}", std::process::id()));
        let settings = Settings::of(folder.join("settings.ini"));
        DRAWS.set(0);
        let mut player = Player::new(HWND::default(), settings, Home::read(), pretended(), Desk::new().unwrap(), None);
        player.apply();
        Stage { player, folder, _explorer }
    }

    /// Lets something happen and returns what the lake was asked, without the words.
    fn asked(&mut self, what: impl FnOnce(&mut Player)) -> String {
        ASKED.take();
        // A minute that begins just now would add to the answer.
        if let Some(minute) = &mut self.player.asked { *minute = conf::now() / MINUTE; }
        what(&mut self.player);
        ASKED.take().iter().map(|asked| asked.split(' ').next().unwrap()).collect::<Vec<_>>().join(" ")
    }

    /// Something is now the case on all screens.
    fn see(&mut self, why: Why) -> String {
        let views = self.player.desk.screens().map(|s| view(s.area, why)).collect();
        self.asked(|player| { player.views = views; player.turn(); })
    }
}

impl Drop for Stage { fn drop(&mut self) { let _ = fs::remove_dir_all(&self.folder); } }

#[test]
fn shows_the_present_first() {
    let mut stage = Stage::new("present");
    WRITING.set(written(0, "Seeblick"));
    // Covered from the start: there is a picture all the same, with its writing already on it and the sky calm around that.
    assert_eq!(stage.see(Covered), "blocks calm blocks draw collect");
    assert_eq!(stage.player.pace, Pace::Rests);
    assert_eq!(stage.asked(|p| p.hear(What::Aged)), "draw collect");
    // Seen again: from scratch, before anything else.
    assert_eq!(stage.see(Seen), "draw");
    assert_eq!(stage.player.pace, Pace::Moves);
    assert_eq!(stage.see(Seen), "", "it moves already");
    // Moving pictures are not asked for.
    assert_eq!(stage.asked(|p| p.hear(What::Aged)), "");
    assert_eq!(stage.asked(|p| p.hear(What::Timer(PICTURE))), "draw");
    assert_eq!(stage.see(Covered), "collect");
}

#[test]
fn does_nothing_while_nobody_is_there() {
    let mut stage = Stage::new("nothing");
    stage.see(Seen);
    for why in [Locked, FullScreen] {
        assert_eq!(stage.see(why), "collect");
        assert_eq!(stage.asked(|p| { p.hear(What::Aged); p.hear(What::Timer(PICTURE)); p.freshen(); }), "");
        assert_eq!(stage.see(Seen), "draw");
    }
}

#[test]
fn paused_by_hand_it_still_shows_the_present() {
    let mut stage = Stage::new("paused");
    stage.see(Seen);
    stage.asked(|p| p.hear(What::Tray(Event::Pause)));
    assert_eq!(stage.player.pace, Pace::Still);
    assert!(Settings::of(stage.folder.join("settings.ini")).now.paused);
    assert!(stage.asked(|p| p.hear(What::Timer(PICTURE))).starts_with("draw"));
    assert!(stage.asked(|p| p.hear(What::Tray(Event::Pause))).contains("blocks draw"));
    assert_eq!(stage.player.pace, Pace::Moves);
}

/// The settings file with this in it, taken over at once.
fn written_down(stage: &mut Stage, text: &str) -> String {
    conf::store(&stage.folder.join("settings.ini"), text).unwrap();
    stage.player.since = None;
    stage.asked(|p| p.hear(What::Written))
}

#[test]
fn settings_take_effect_at_once() {
    let mut stage = Stage::new("settings");
    WRITING.set(written(1, "12"));
    stage.see(Covered);
    let main = stage.player.desk.screens().next().unwrap().clone();
    assert_eq!(stage.player.calm.len(), 1);
    // The block of 20 x 10 in the upper left corner.
    let asked = written_down(&mut stage, "[spots]\nhours = top left 3 4\n[words]\nlanguage = pl\n");
    assert!(asked.contains("settings") && asked.contains("calm") && asked.contains("blocks draw"), "{asked}");
    let (left, top) = (main.fit.left + 3, main.fit.top + 4);
    assert_eq!(stage.player.calm, [Area { left, top, right: left + 20, bottom: top + 10 }]);
    assert!(stage.player.told.starts_with("language = pl\n"));
    assert_eq!(stage.asked(|p| p.hear(What::Timer(FILE))), "", "nothing new");
    // No lake on any screen: nothing moves, whatever can be seen.
    let sections: String = stage.player.desk.screens().map(|s| format!("[screen {}]\nlake = no\n", s.name)).collect();
    written_down(&mut stage, &sections);
    stage.see(Seen);
    assert_eq!((stage.player.pace, stage.player.fresh, stage.player.calm.len()), (Pace::Rests, false, 0));
}

#[test]
fn a_wrong_answer_keeps_the_writing() {
    let mut stage = Stage::new("wrong");
    WRITING.set(written(0, "Seeblick"));
    stage.see(Seen);
    WRITING.set(vec![0x5a; 300]);
    stage.asked(|p| { p.asked = None; p.picture(); });
    assert_eq!(stage.player.blocks[0].1.lines[0].text, "Seeblick");
}

#[test]
fn a_broken_lake_ends_the_program() {
    let mut stage = Stage::new("broken");
    stage.see(Seen);
    DRAWS.set(-2);
    for _ in 1..PATIENCE { assert_eq!(stage.asked(|p| p.picture()), "draw"); }
    // One good picture in between, and it starts again.
    DRAWS.set(0);
    stage.player.picture();
    DRAWS.set(-2);
    for _ in 1..PATIENCE { stage.player.picture(); }
    assert_eq!(END.get(), None);
    stage.player.picture();
    assert_eq!(END.take(), Some(false));
    // The next one says so again.
    stage.player.picture();
    assert_eq!(END.take(), Some(false));
}

#[test]
fn a_dragged_block_costs_nothing_else() {
    let mut stage = Stage::new("dragged");
    WRITING.set(written(1, "12"));
    stage.see(Seen);
    for x in 1..20 {
        assert_eq!(written_down(&mut stage, &format!("[spots]\nhours = top left {x} 4\n")), "calm blocks");
        assert_eq!(stage.player.calm[0].left, stage.player.desk.screens().next().unwrap().fit.left + x);
    }
    // Faster than the eye: the last one comes a moment later.
    conf::store(&stage.folder.join("settings.ini"), "[spots]\nhours = top left 50 4\n").unwrap();
    assert_eq!(stage.asked(|p| p.hear(What::Written)), "");
    std::thread::sleep(Duration::from_millis(EVEN as u64));
    assert_eq!(stage.asked(|p| p.hear(What::Timer(FILE))), "calm blocks");
    // Not even that while nobody is there.
    stage.see(Locked);
    assert_eq!(written_down(&mut stage, "[spots]\nhours = top left 60 4\n"), "");
    assert!(stage.see(Seen).contains("calm"));
    // Whatever else is new counts too, even if it comes along with a new place of a block.
    assert!(written_down(&mut stage, "[spots]\nhours = top left 61 4\n[lake]\nanimals = 3\n").starts_with("settings"));
}

const HOME: &str = "[place]\nname = A\nlatitude = 1\nlongitude = 2\n";
const AWAY: &str = "[place]\nname = B\nlatitude = 3\nlongitude = 4\n";

#[test]
fn the_first_picture_waits_for_the_weather() {
    let mut stage = Stage::new("arrival");
    // Chosen before anything was to be seen.
    assert_eq!(written_down(&mut stage, HOME), "");
    assert!(stage.player.waits);
    assert_eq!(stage.see(Seen), "");
    assert_eq!(stage.asked(|p| p.hear(What::Timer(PICTURE))), "");
    // The new weather, and only then the picture.
    stage.player.news.as_mut().unwrap().pretend("{}");
    assert_eq!(stage.asked(|p| p.hear(What::Tray(Event::News))), "settings forecast forecast blocks draw collect");
    assert!(stage.player.shown && !stage.player.waits);
    // From the next start on it is there from the first picture on.
    let settings = Settings::of(stage.folder.join("settings.ini"));
    ASKED.take();
    let start = |settings: Settings| { let mut next = Player::new(HWND::default(), settings, Home::read(), pretended(), Desk::new().unwrap(), None); next.apply(); next };
    let told = || ASKED.take().iter().any(|asked| asked.starts_with("forecast {}"));
    assert!(!start(settings).waits && told());
    // One from yesterday counts only if nothing newer comes in time.
    fs::File::options().write(true).open(stage.folder.join("forecast.json")).unwrap().set_modified(std::time::SystemTime::now() - Duration::from_secs(80_000)).unwrap();
    let mut next = start(Settings::of(stage.folder.join("settings.ini")));
    assert!(next.waits && !told());
    next.hear(What::Timer(PLACE));
    assert!(!next.waits && told());
}

#[test]
fn another_place_comes_with_its_weather() {
    let mut stage = Stage::new("travel");
    stage.see(Seen);
    // The old picture goes on, with the old name.
    let asked = written_down(&mut stage, HOME);
    assert!(stage.player.waits && !asked.contains("settings") && !asked.contains("forecast"), "{asked}");
    assert!(stage.asked(|p| p.hear(What::Timer(PICTURE))).contains("draw"));
    // Nothing came in time: fair weather. When it does come later, it counts at once.
    assert_eq!(stage.asked(|p| p.hear(What::Timer(PLACE))), "settings forecast");
    stage.player.news.as_mut().unwrap().pretend("{}");
    assert_eq!(stage.asked(|p| p.hear(What::Tray(Event::News))), "forecast");
    // The next one brings nonsense: nothing of it is kept.
    written_down(&mut stage, AWAY);
    stage.player.news.as_mut().unwrap().pretend("nonsense}");
    assert_eq!(stage.asked(|p| p.hear(What::Tray(Event::News))), "settings forecast forecast");
    let news = stage.player.news.as_ref().unwrap();
    assert!(!stage.player.waits && news.text().is_none() && news.due(true).unwrap() > Duration::from_secs(50));
}
