# The settings window

`seewetter-settings.exe` shows the main screen in small, with the real lake of `lake.dll` and the stored forecast, and the few things that
can be chosen. Every change is written at once; the background program follows (see [its README](../player/README.md)). `../build.sh` makes it.

- `ui/`: the window in Slint. `parts.slint` has the controls, `window.slint` the rest.
- `src/window.rs` brings the parts together. `spots.rs` says where writing may stand and what it catches on, `small.rs` makes the pictures,
  `look.rs` takes the colours of the window from the lake, `say.rs` has all words in eight languages.
- Settings, weather, lake and words come from the sources of the player, by path. Nothing there has to know about this window.
- The picture is made in the pixels of the screen, in whole and half steps, and always begins on a whole one. If the window library
  enlarged it, rows would come out uneven.

`licenses.txt` has the licence texts of everything by others. After a change of a `Cargo.lock` run `python licenses.py`.

To look at it without a person: `cargo build --release --features fake`, then `--play "wear dark; wait 500; shot C:/look/a.ppm; quit"`; see
`src/fake.rs`. For tests `SEEWETTER_HOME` names another folder for the files.
