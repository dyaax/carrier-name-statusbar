#!/system/bin/sh
# Diagnostics. Read-only.
MODDIR=${0%/*}
echo "== Build"
getprop ro.build.display.id
echo "One UI $(getprop ro.build.version.oneui), API $(getprop ro.build.version.sdk)"
echo "== Settings"
sh "$MODDIR/ctl.sh" status
echo "== SIMs (slot 1,slot 2)"
echo "state:   $(getprop gsm.sim.state)"
echo "network: $(getprop gsm.operator.alpha)"
echo "roaming: $(getprop gsm.operator.isroaming)"
echo "== Lock screen name, as composed by Samsung"
# One UI 7 | One UI 8.5 and 9
logcat -d -s CarrierTextController | grep -oE 'setCarrierText.*|location: Keyguard.*' | tail -n 1
echo "== Hook log"
sh "$MODDIR/ctl.sh" log | tail -n 15
echo
echo "hook=loaded      working"
echo "hook=not-loaded  enable it in LSPosed with scope System UI, then reboot"
echo "hook=unsupported this SystemUI is different, the clock is left as it was"
