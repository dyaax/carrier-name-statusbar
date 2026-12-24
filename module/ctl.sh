#!/system/bin/sh
# Settings for Carrier Name Status Bar. Also available as: su -c carrierbar <command>
# SystemUI cannot read /data/adb, so the config file is published to Settings.Global,
# where the hook watches it. Changes apply at once, without a restart.
CONF=/data/adb/carrier_statusbar.conf
PKG=net.dya.carrierstatusbar

usage() {
  cat <<EOF
carrierbar status                                  settings and hook state
carrierbar on | off                                switch at once
carrierbar carrier lockscreen|data|sim1|sim2|both  which name
carrierbar show home|always                        where
carrierbar apply                                   re-read $CONF
carrierbar log                                     hook messages and errors
EOF
}

get() { sed -n "s/^$1=\([a-z0-9]*\).*/\1/p" "$CONF" | tail -n 1; }

put() {
  if grep -q "^$1=" "$CONF"; then sed -i "s/^$1=.*/$1=$2/" "$CONF"; else echo "$1=$2" >> "$CONF"; fi
}

valid() {
  case "$1=$2" in
    ENABLED=0|ENABLED=1|SHOW=home|SHOW=always) return 0 ;;
    CARRIER=lockscreen|CARRIER=data|CARRIER=sim1|CARRIER=sim2|CARRIER=both) return 0 ;;
  esac
  return 1
}

# A missing or mistyped value falls back to the default instead of breaking the status bar.
load() {
  ENABLED=$(get ENABLED); valid ENABLED "$ENABLED" || ENABLED=1
  CARRIER=$(get CARRIER); valid CARRIER "$CARRIER" || CARRIER=lockscreen
  SHOW=$(get SHOW); valid SHOW "$SHOW" || SHOW=home
}

apply() {
  load
  settings put global carrier_statusbar_carrier "$CARRIER"
  settings put global carrier_statusbar_show "$SHOW"
  if [ "$ENABLED" = 1 ]; then
    settings put global carrier_statusbar_token "$(settings get global boot_count)"
  else
    settings delete global carrier_statusbar_token >/dev/null
  fi
}

change() { valid "$1" "$2" || { usage; exit 2; }; put "$1" "$2"; apply; }

hook_log() { cat /data/adb/lspd/log/modules_*.log 2>/dev/null | grep -o 'CarrierStatusBar: .*'; }

status() {
  load
  echo "enabled=$ENABLED"
  echo "carrier=$CARRIER"
  echo "show=$SHOW"
  if ! pm path --user 0 "$PKG" >/dev/null 2>&1; then echo "hook=app-missing"
  elif hook_log | grep -q 'hooks installed'; then echo "hook=loaded"
  elif hook_log | grep -q 'NOT installed'; then echo "hook=unsupported"
  else echo "hook=not-loaded"; fi
}

[ -f "$CONF" ] || cp "$(dirname "$(readlink -f "$0")")/config.default" "$CONF" || exit 1
case "$1" in
  status) status ;;
  on) change ENABLED 1 ;;
  off) change ENABLED 0 ;;
  carrier) change CARRIER "$2" ;;
  show) change SHOW "$2" ;;
  apply) apply ;;
  log) hook_log ;;
  *) usage; exit 2 ;;
esac
