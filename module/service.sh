#!/system/bin/sh
# Runs at boot only while the module is enabled. Publishing the settings (with this boot's
# number) is what arms the hook, so a disabled module leaves Samsung's clock alone.
MODDIR=${0%/*}
until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 2; done
ln -sf "$MODDIR/ctl.sh" /data/adb/ksu/bin/carrierbar
if sh "$MODDIR/ctl.sh" apply; then
  log -t CarrierStatusBar "module started"
else
  log -p e -t CarrierStatusBar "could not publish settings"
fi
