# The background program

`seewetter.exe` draws the lake behind the desktop icons. It needs `lake.dll` in its own folder. `../build.sh` makes both.

| Start | What it does |
| --- | --- |
| `seewetter.exe` | Shows the lake. Opens the settings if the lake runs already, or if no place has been chosen yet. |
| `seewetter.exe --quiet` | Shows the lake and opens nothing. Does nothing if it runs already. Windows starts it this way too. |
| `seewetter.exe --place <name>` | Looks a place up and takes its weather from now on. |
| `seewetter.exe --quit` | Ends the lake and comes back when it is gone. 0 if no lake runs any more, 1 if it is still there after 5 seconds. |

"The settings" are `seewetter-settings.exe` in the same folder, started without arguments. Without that program it is the settings
file in the user's editor; but a first start without a place then opens nothing.

## Files

Everything is in one folder: `Seewetter` in the folder that Windows has for local data of programs (`%LOCALAPPDATA%`). For tests the
variable `SEEWETTER_HOME` names another folder, which then holds the files directly. Programs that are started from here get it passed on.

- `settings.ini`: the settings, see `src/conf.rs`.
- `forecast.json`: the last forecast that the lake could use.

## For the settings program

**Does the lake run?** There is a window of the class `Seewetter.Control` as long as it does:
`FindWindowW(L"Seewetter.Control", NULL)`. It is never visible. Asking costs next to nothing, so once a second is fine. After a start it
takes about a tenth of a second until it is there.

**Start** it with `seewetter.exe --quiet`. (Without `--quiet` it would open the settings again as long as there is no place.)
**End** it with `seewetter.exe --quit`.

**Change something:** only write `settings.ini`. The lake watches its folder and follows at once, at most 20 times a second. While
only the two `[spots]` change, the blocks just move and nothing else is done, so the file may be written as often as somebody drags a
block. Anything else takes effect with the next picture. A new place comes together with its weather, at the latest after 1.5 seconds.
Blocks never stand on the taskbar, whatever the file says.
Write as `Settings::edit` does: beside the file, then rename. If somebody writes right into the file, the lake waits until it is
closed.

**Messages** to that window, for `PostMessageW` with both parameters 0. None of them is needed for the above.

| Message | Meaning |
| --- | --- |
| `WM_APP + 1` | Open the settings. |
| `WM_APP + 2` | The settings have been written. |
| `WM_CLOSE` | End the lake. |

**Start with Windows** is the value `start with windows` in the section `[windows]`. The lake itself makes and removes the entry, also
after it has been moved to another folder. While the lake does not run, nothing happens until its next start, so the settings program
then does it itself, with the same function. If somebody has switched it off in the Task Manager, that counts, and only they can take it
back there.
