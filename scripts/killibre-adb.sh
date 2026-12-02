#!/usr/bin/env bash
set -euo pipefail

usage() {
    cat <<'EOF'
Usage:
  killibre-adb.sh <command> [options]

Commands:
  status          Show current PLAY_AUDIO and VIBRATE AppOps modes for Libre
  block           Force PLAY_AUDIO deny on the detected (or specified) Libre package
  unblock         Restore PLAY_AUDIO allow on the Libre package
  grant-listener  Enable NotificationListenerService, RECEIVE_SENSITIVE_NOTIFICATIONS & Doze exemption
  diagnose        Inspect Libre channels, AppOps, listener binding & active Libre/Killibre notifications

Options:
  -s, --serial <serial>   Target ADB device serial (required when multiple devices are attached)
  -p, --package <pkg>     Override FreeStyle Libre package name (auto-detected if omitted)
      --vibrate           Also deny/allow VIBRATE when running block/unblock
  -h, --help              Show this help text

Examples:
  ./scripts/killibre-adb.sh status
  ./scripts/killibre-adb.sh block --package com.abbott.adc.freestyle.libre.us
  ./scripts/killibre-adb.sh grant-listener --serial <pixel7-serial>
  ./scripts/killibre-adb.sh diagnose --serial <pixel7-serial>
EOF
}

if [[ $# -eq 0 ]]; then
    usage
    exit 1
fi

COMMAND=""
SERIAL=""
PACKAGE=""
INCLUDE_VIBRATE=0

while [[ $# -gt 0 ]]; do
    case "$1" in
        status|block|unblock|grant-listener|diagnose)
            if [[ -n "$COMMAND" ]]; then
                echo "Error: multiple commands specified ('$COMMAND' and '$1')." >&2
                exit 2
            fi
            COMMAND="$1"
            shift
            ;;
        -s|--serial)
            [[ $# -lt 2 ]] && { echo "Error: --serial requires an argument." >&2; exit 2; }
            SERIAL="$2"
            shift 2
            ;;
        -p|--package)
            [[ $# -lt 2 ]] && { echo "Error: --package requires an argument." >&2; exit 2; }
            PACKAGE="$2"
            shift 2
            ;;
        --vibrate)
            INCLUDE_VIBRATE=1
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo "Error: unknown argument '$1'." >&2
            usage >&2
            exit 2
            ;;
    esac
done

if [[ -z "$COMMAND" ]]; then
    echo "Error: missing command (status, block, unblock, grant-listener, or diagnose)." >&2
    usage >&2
    exit 2
fi

if ! command -v adb >/dev/null 2>&1; then
    echo "Error: 'adb' not found in PATH." >&2
    exit 1
fi

if [[ -z "$SERIAL" ]]; then
    mapfile -t ATTACHED_DEVICES < <(adb devices | awk 'NR>1 && $2=="device" {print $1}')
    if [[ ${#ATTACHED_DEVICES[@]} -eq 0 ]]; then
        echo "Error: no authorized ADB devices attached. Enable USB or Wireless Debugging." >&2
        exit 1
    elif [[ ${#ATTACHED_DEVICES[@]} -gt 1 ]]; then
        echo "Error: multiple ADB devices attached; re-run with --serial <id>:" >&2
        for dev in "${ATTACHED_DEVICES[@]}"; do
            model=$(adb -s "$dev" shell getprop ro.product.model 2>/dev/null | tr -d '\r' || true)
            echo "  - $dev (${model:-unknown})" >&2
        done
        exit 1
    else
        SERIAL="${ATTACHED_DEVICES[0]}"
    fi
fi

ADB=(adb -s "$SERIAL")

if [[ "$COMMAND" == "grant-listener" ]]; then
    LISTENER="com.killibre.app/com.killibre.app.alerts.LibreNotificationListenerService"
    echo "Granting NotificationListenerService on $SERIAL: $LISTENER"
    "${ADB[@]}" shell cmd notification allow_listener "$LISTENER"
    echo "Granting POST_NOTIFICATIONS runtime permission to com.killibre.app on $SERIAL..."
    "${ADB[@]}" shell pm grant com.killibre.app android.permission.POST_NOTIFICATIONS 2>/dev/null || true
    echo "Granting DND policy access (allow_dnd) to com.killibre.app on $SERIAL..."
    "${ADB[@]}" shell cmd notification allow_dnd com.killibre.app 2>/dev/null || true
    echo "Granting RECEIVE_SENSITIVE_NOTIFICATIONS (Android 15+) on $SERIAL..."
    "${ADB[@]}" shell appops set com.killibre.app RECEIVE_SENSITIVE_NOTIFICATIONS allow 2>/dev/null || true
    echo "Adding com.killibre.app to Doze idle whitelist..."
    "${ADB[@]}" shell dumpsys deviceidle whitelist +com.killibre.app 2>/dev/null || true
    echo "RECEIVE_SENSITIVE_NOTIFICATIONS status:"
    "${ADB[@]}" shell appops get com.killibre.app RECEIVE_SENSITIVE_NOTIFICATIONS 2>/dev/null | tr -d '\r' || true
    echo "Done."
    exit 0
fi

if [[ -z "$PACKAGE" ]]; then
    mapfile -t LIBRE_PACKAGES < <(
        "${ADB[@]}" shell pm list packages 2>/dev/null \
            | tr -d '\r' \
            | sed -n 's/^package://p' \
            | grep -Ei 'freestylelibre|libre3|librelink|abbott.*libre' || true
    )

    if [[ ${#LIBRE_PACKAGES[@]} -eq 0 ]]; then
        echo "Error: could not auto-detect any FreeStyle Libre package on $SERIAL." >&2
        echo "Pass one explicitly with --package (e.g. --package com.freestylelibre3.app.us)." >&2
        exit 1
    fi

    for candidate in "${LIBRE_PACKAGES[@]}"; do
        if [[ "$candidate" == com.freestylelibre3.app.* ]]; then
            PACKAGE="$candidate"
            break
        fi
    done
    if [[ -z "$PACKAGE" ]]; then
        for candidate in "${LIBRE_PACKAGES[@]}"; do
            if [[ "$candidate" == com.abbott.adc.freestyle.libre.* ]]; then
                PACKAGE="$candidate"
                break
            fi
        done
    fi
    if [[ -z "$PACKAGE" ]]; then
        for candidate in "${LIBRE_PACKAGES[@]}"; do
            if [[ "$candidate" == com.freestylelibre* && "$candidate" != *librelinkup* ]]; then
                PACKAGE="$candidate"
                break
            fi
        done
    fi
    if [[ -z "$PACKAGE" ]]; then
        for candidate in "${LIBRE_PACKAGES[@]}"; do
            if [[ "$candidate" != *librelinkup* ]]; then
                PACKAGE="$candidate"
                break
            fi
        done
    fi
    if [[ -z "$PACKAGE" ]]; then
        PACKAGE="${LIBRE_PACKAGES[0]}"
    fi
    echo "Detected Libre package: $PACKAGE"
fi

if [[ ! "$PACKAGE" =~ ^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$ ]]; then
    echo "Error: invalid Android package name '$PACKAGE'." >&2
    exit 2
fi

print_status() {
    echo "PLAY_AUDIO status for $PACKAGE on $SERIAL:"
    "${ADB[@]}" shell appops get "$PACKAGE" PLAY_AUDIO | tr -d '\r'
    echo "VIBRATE status for $PACKAGE on $SERIAL:"
    "${ADB[@]}" shell appops get "$PACKAGE" VIBRATE | tr -d '\r'
}

case "$COMMAND" in
    status)
        print_status
        ;;
    block)
        echo "Blocking PLAY_AUDIO for $PACKAGE on $SERIAL..."
        "${ADB[@]}" shell appops set "$PACKAGE" PLAY_AUDIO deny
        if [[ "$INCLUDE_VIBRATE" -eq 1 ]]; then
            echo "Blocking VIBRATE for $PACKAGE on $SERIAL..."
            "${ADB[@]}" shell appops set "$PACKAGE" VIBRATE deny
        fi
        print_status
        ;;
    unblock)
        echo "Restoring PLAY_AUDIO for $PACKAGE on $SERIAL..."
        "${ADB[@]}" shell appops set "$PACKAGE" PLAY_AUDIO allow
        if [[ "$INCLUDE_VIBRATE" -eq 1 ]]; then
            echo "Restoring VIBRATE for $PACKAGE on $SERIAL..."
            "${ADB[@]}" shell appops set "$PACKAGE" VIBRATE allow
        fi
        print_status
        ;;
    diagnose)
        print_status
        echo "Killibre RECEIVE_SENSITIVE_NOTIFICATIONS:"
        "${ADB[@]}" shell appops get com.killibre.app RECEIVE_SENSITIVE_NOTIFICATIONS 2>/dev/null | tr -d '\r' || true
        echo "Killibre Doze whitelist:"
        "${ADB[@]}" shell dumpsys deviceidle whitelist 2>/dev/null | tr -d '\r' | grep -i killibre || echo "(not whitelisted)"
        echo "Enabled notification listeners matching Killibre:"
        "${ADB[@]}" shell settings get secure enabled_notification_listeners 2>/dev/null | tr -d '\r' | tr ':' '\n' | grep -i killibre || echo "(none)"
        echo "Active Libre & Killibre notification records + channel settings:"
        "${ADB[@]}" shell dumpsys notification --noredact 2>/dev/null | tr -d '\r' | awk -v pkg="$PACKAGE" '
            function matches_target(s) {
                return index(s, pkg) > 0 || index(s, "com.killibre.app") > 0
            }
            /NotificationRecord\(/ { in_cfg = 0; in_rec = matches_target($0); if (in_rec) print; next }
            /AppSettings: / { in_rec = 0; in_cfg = matches_target($0); if (in_cfg) print; next }
            in_rec {
                if (/^[^ ]/ || /^  [^ ]/) { in_rec = 0 }
                else { print; next }
            }
            in_cfg {
                if (/^[[:space:]]*$/ || /^[^ ]/ || /^  [^ ]/) { in_cfg = 0 }
                else { print }
            }
        ' | head -n 160
        ;;
esac
