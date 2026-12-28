# Sourced by the KernelSU Next installer.
PKG=net.dya.carrierstatusbar
APK=CarrierStatusBar.apk
TMPAPK=/data/local/tmp/$APK

[ "$KSU" = true ] || abort "! This module is for KernelSU Next"
[ "$BOOTMODE" = true ] || abort "! Install from the KernelSU Next app, not from recovery"
case "$API" in
  35|37) ;;
  *) abort "! Needs One UI 7 (Android 15) or One UI 9 (Android 17), found API $API" ;;
esac
[ -n "$(getprop ro.build.version.oneui)" ] || abort "! This is not a One UI ROM"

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
