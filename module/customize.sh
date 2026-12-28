# Sourced by the KernelSU Next installer.
PKG=net.dya.carrierstatusbar
APK=CarrierStatusBar.apk
TMPAPK=/data/local/tmp/$APK

[ "$KSU" = true ] || abort "! This module is for KernelSU Next"
[ "$BOOTMODE" = true ] || abort "! Install from the KernelSU Next app, not from recovery"
ONEUI=$(getprop ro.build.version.oneui)
[ -n "$ONEUI" ] || abort "! This is not a One UI ROM"
case "$API" in
  35|37) OK=1 ;;
  36) [ "$ONEUI" -ge 80500 ] && OK=1 || OK=0 ;;  # One UI 8.0 has the same API, but is unchecked
  *) OK=0 ;;
esac
[ "$OK" = 1 ] || abort "! Needs One UI 7, 8.5 or 9, found One UI $ONEUI (API $API)"

ui_print "- ROM: $(getprop ro.build.display.id)"
[ -d /data/adb/modules/zygisk_lsposed ] || \
  ui_print "! LSPosed not found: the module does nothing without it"

# system_server cannot read /data/adb, so install from /data/local/tmp.
cp "$MODPATH/$APK" "$TMPAPK" || abort "! Cannot copy APK"
chmod 644 "$TMPAPK"
OUT=$(pm install -r --user 0 "$TMPAPK" 2>&1)
rm -f "${TMPAPK:?}" "${MODPATH:?}/${APK:?}"
case "$OUT" in
  *Success*) ui_print "- LSPosed module app installed" ;;
  *) abort "! APK install failed: $OUT" ;;
esac

chmod 755 "$MODPATH/ctl.sh"  # runs as the carrierbar command

[ -f /data/adb/carrier_statusbar.conf ] && ui_print "- Keeping your settings"
ui_print "- NEXT: LSPosed > Modules > Carrier Name Status Bar >"
ui_print "  enable, tick System UI, then reboot."
