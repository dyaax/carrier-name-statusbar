# Carrier Name Status Bar (One UI 7, 8.5 and 9)

A KernelSU Next module that shows the carrier name in place of the status bar clock on the home
screen. In apps the clock comes back. The lock screen and the notification panel stay as Samsung
made them.

The name goes into Samsung's own clock view, so position, font, size, colour changes and icon
spacing are the stock ones. There is no overlay, and no system file is changed.

**Before**

![Status bar with the clock](images/off.png)

**After**

![Status bar with the carrier name A1 • MTEL in place of the clock](images/lockscreen.png)

**Download**

- One UI 7 and 9: [latest release](https://github.com/dyaax/carrier-name-statusbar/releases/latest) (1.1.0)
- One UI 8.5: [1.2.0 beta](https://github.com/dyaax/carrier-name-statusbar/releases/tag/v1.2.0), not yet run on a phone

Supported versions:

| | How it was checked | Module version |
|---|---|---|
| One UI 9 / Android 17 | Run on a Galaxy S10+ (UN1CA 3.2.1, Zygisk Next) | 1.1.0 |
| One UI 8.5 / Android 16 | **Code check only, never run on a phone** (SystemUI from ApricityROM 8.5 Beta v2) | 1.2.0 |
| One UI 7 / Android 15 | Run on a Galaxy S10+ (ExtremeROM Nexus 2.6.1, ReZygisk) | 1.0.0 |

Both phone tests used an SM-G975F with LSPosed 2.2.3. The hook has not changed since version 1.1.0.
On One UI 7, versions after 1.0.0 were only checked against the SystemUI file. One UI 8.0 is not
supported: it was not checked, and the installer refuses it, like all other versions. Other phones and
ROMs are not tested. Use it at your own risk, and read
[If something goes wrong](#if-something-goes-wrong) first.

If you try the beta on One UI 8.5, please [open an issue](https://github.com/dyaax/carrier-name-statusbar/issues)
and say whether it works.

## All variants

Taken on a phone with A1 in SIM 1 and MTEL in SIM 2, which is also the mobile data SIM.
The pictures are from One UI 7, with notification icons hidden. One UI 9 looks the same.

**Name to show**

| Setting | Home screen |
|---|---|
| Same as lock screen (default) | ![A1 • MTEL](images/lockscreen.png) |
| Mobile data SIM | ![MTEL](images/data.png) |
| SIM 1 | ![A1](images/sim1.png) |
| SIM 2 | ![MTEL](images/sim2.png) |
| Both SIMs | ![A1 \| MTEL](images/both.png) |
| Off | ![Clock](images/off.png) |

**Where to show it**

| Setting | Inside an app |
|---|---|
| Home screen only (default) | ![Clock](images/app-home-only.png) |
| Everywhere | ![A1 • MTEL](images/app-everywhere.png) |
| Everywhere, light theme | ![A1 • MTEL in dark grey](images/app-everywhere-light.png) |

## Install

You need KernelSU Next, a Zygisk module (ReZygisk or Zygisk Next) and LSPosed.

1. Download the ZIP for your One UI version, see the links at the top. Install it in KernelSU Next >
   Modules > Install. Don't unzip it, and don't reboot yet.
2. LSPosed > Modules > Carrier Name Status Bar > enable, and tick **System UI** only.
3. Reboot.

To update, install the new ZIP over the old one and reboot. Your settings are kept.

## Settings

Open the module's page in KernelSU Next, or use a root shell. Changes apply at once.

<img src="images/settings.png" alt="Settings page in KernelSU Next" width="270">

| Command | What it does |
|---|---|
| `su -c "carrierbar status"` | Shows the settings and whether the hook is loaded |
| `su -c "carrierbar on"` / `off` | Switches the carrier name on or off |
| `su -c "carrierbar carrier lockscreen"` | Same text as the lock screen (default) |
| `su -c "carrierbar carrier data"` | The SIM used for mobile data |
| `su -c "carrierbar carrier sim1"` / `sim2` | That SIM only |
| `su -c "carrierbar carrier both"` | Both names, for example `A1 SRB \| mts` |
| `su -c "carrierbar show home"` | Home screen only (default) |
| `su -c "carrierbar show always"` | In apps too, never on the lock screen |
| `su -c "carrierbar log"` | Messages and errors from the hook |

The settings are stored in `/data/adb/carrier_statusbar.conf`. If you edit that file by hand, run
`su -c "carrierbar apply"`. A mistyped value falls back to its default.

Good to know:

- No name is built in. Everything comes from what Samsung's lock screen receives.
- In airplane mode, without a SIM, or when the chosen SIM is off, you see the lock screen's text.
- If there is no text at all, the clock stays.
- Names wider than 40% of the screen are shortened with "…".
- In the first seconds after a boot the clock is shown, and settings can react slowly.

## What it changes

| Component | Change |
|---|---|
| SystemUI, `QSClockIndicatorView.notifyTimeChanged` | Hooked in memory: writes the name instead of the time |
| SystemUI, `CarrierTextController$1.updateCarrierInfo` | Hooked in memory: reads the lock screen's carrier text |
| SystemUI, `TaskStackChangeListeners` | One listener added, to know when the launcher is in front |
| App `net.dya.carrierstatusbar` | Installed; holds the hook, has no icon, permissions or services |
| `Settings.Global` | Three keys: `carrier_statusbar_token`, `_carrier`, `_show` |
| `/data/adb/carrier_statusbar.conf` | Settings file |
| `/data/adb/ksu/bin/carrierbar` | Link to the command |

Not touched: kernel, boot image, `/system`, SystemUI.apk, SIM and network settings.

## Turning it off and uninstalling

- **For now:** `su -c "carrierbar off"`. The clock is back at once.
- **Disable:** switch the module off in KernelSU Next and reboot. The hook only works if the module
  started during the current boot.
- **Uninstall:** remove the module in KernelSU Next and reboot. This also removes the app, the
  settings file, the command and the three settings keys.

## If something goes wrong

- If the hook hits an error, it logs it once and leaves the clock to Samsung. On a SystemUI version
  that lacks one of the hooked parts, it installs no hooks.
- From a PC, without root: `adb shell settings delete global carrier_statusbar_token` brings the
  clock back.
- If SystemUI restarts many times in a short time, LSPosed pauses **all** its modules until the next
  reboot. The clock is then back too.
- As a last resort, boot into KernelSU's safe mode, which disables all modules.
- After a ROM update, run `su -c "carrierbar status"`. `hook=unsupported` means that Samsung changed
  SystemUI and the module needs an update.

## Test results

Both phone rounds had A1 in SIM 1 and MTEL (roaming, mobile data) in SIM 2.

### One UI 8.5, version 1.2.0, 28 December 2026

Not run on a phone. The SystemUI code was compared with One UI 9:

- All 12 parts that the hook uses exist, and so do the Android methods it needs.
- The code that writes the clock and passes on the carrier name works the same way.
- The installer check was tested with simulated versions: it accepts 8.5 and refuses 8.0.

### One UI 9, version 1.1.0, 28 December 2026

| # | Test | Result |
|---|---|---|
| 1 | Carrier replaces the clock on the home screen | Pass |
| 2 | Clock returns in apps and in recents | Pass, 22 of 22 app switches |
| 3 | Name is back after returning home | Pass, 12 of 12 screenshots, each right after a screen rotation |
| 4 | Clock shows the current time after a minute on the home screen | Pass |
| 5 | Lock screen and Quick Settings | Pass, Samsung's own `A1 • MTEL` and header |
| 6 | All five name settings, off and on, "everywhere" | Pass |
| 7 | Light and dark icon colours | Pass |
| 8 | SIM 1 off and on, airplane mode on and off | Pass, no reboot needed |
| 9 | Works after a reboot | Pass, one reboot |

No hook errors and no crash were in the log. As on One UI 7, the clock can flash briefly if the screen
rotates at the moment you go home. Not repeated on One UI 9: long names, many notifications at once,
moving mobile data to the other SIM, and updating from an older version of the module.

### One UI 7, version 1.0.0, 24 December 2026

| # | Test | Result |
|---|---|---|
| 1 | Carrier replaces the clock on the home screen | Pass |
| 2 | Clock returns in apps and in recents | Pass, 50 of 50 app switches |
| 3 | Lock screen unchanged | Pass, Samsung's own `A1 • MTEL` |
| 4 | Name follows SIM changes, no reboot | Pass: SIM 1 off and on, mobile data moved to the other SIM and back |
| 5 | Name follows network changes | Partly: airplane mode on and off passes. A change of operator was not tested |
| 6 | Roaming | Partly: the roaming SIM shows `MTEL`. Entering or leaving roaming was not tested |
| 7 | Dual SIM, all five name settings | Pass |
| 8 | Notification panel and Quick Settings | Pass, Samsung's own header |
| 9 | No overlap with notification icons | Pass, also with several notifications and long names |
| 10 | Survives a reboot | Pass, two reboots |

Also passed: light and dark icon colours, the "everywhere" setting, the settings page, `carrierbar`,
unlocking straight to the home screen, and updating with settings kept. There were no hook errors
and no SystemUI crash in the log after the last reboot.

A bug found and fixed on the way: right after leaving an app, the clock could stay on the home screen
(1 of 12 tries with a screen rotation just before). With the fix, 24 of 24 tries ended correctly. If
the screen rotates at the same moment, the clock can still be visible for about 0.2 seconds.

Not tested on either version:

- Uninstalling, and disabling the module followed by a reboot. Only the mechanism was tested: when the
  module has not started in the current boot, the clock stays.
- No SIM at all, no service, and adding or removing an eSIM.
- Landscape with a visible status bar. The app used for the test hides it.
- Battery use over time. The hook has no polling and only runs when something changes.

## Building

`python build.py` needs JDK 17+ and the Android SDK, and writes the ZIP to `dist/`.
`python build.py SystemUI.apk` also checks that everything the hook uses exists in that SystemUI. It
accepts several files at once.

The first build creates its own signing key in `signing/`, which is not part of this repository. A ZIP
you build yourself therefore can't update the released version: uninstall that one first. Keep your
key, or your own updates won't install either.

| Path | Contents |
|---|---|
| `app/` | The hook (`Hook.java`) and its manifest |
| `module/` | The KernelSU module: installer, boot script, `carrierbar` command, settings page |
| `xposed-stubs/` | Interfaces needed only for compiling |

## License

[MIT](LICENSE)
