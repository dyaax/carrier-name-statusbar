#!/system/bin/sh
# Runs early in boot, before the package manager is up, so finish in the background.
rm -f /data/adb/carrier_statusbar.conf /data/adb/ksu/bin/carrierbar
(
  until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 3; done
  pm uninstall --user 0 net.dya.carrierstatusbar
  for key in token carrier show; do settings delete global carrier_statusbar_$key; done
) >/dev/null 2>&1 &
