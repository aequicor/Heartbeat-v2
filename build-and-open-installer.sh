#!/bin/sh
set -eu

cd "$(dirname -- "$0")"

wait_for_enter() {
    if [ -t 0 ]; then
        printf '\nPress Enter to close this window...'
        read -r _ || true
    fi
}

escape_uri() {
    printf '%s' "$1" | sed -e 's/%/%25/g' -e 's/ /%20/g' -e 's/#/%23/g' -e 's/?/%3F/g'
}

print_link() {
    printf '\033]8;;%s\033\\%s\033]8;;\033\\\n' "$1" "$1"
}

case "$(uname -s)" in
    Darwin)
        task=packageDmg
        format=dmg
        ;;
    Linux)
        task=packageDeb
        format=deb
        ;;
    *)
        printf '%s\n' 'Unsupported host. On Windows, run build-and-open-installer.bat.' >&2
        exit 1
        ;;
esac

./gradlew ":platform:desktop:$task"

package_dir="$PWD/platform/desktop/build/compose/binaries/main/$format"
set -- "$package_dir"/*."$format"
if [ "$#" -ne 1 ] || [ ! -f "$1" ]; then
    printf 'Expected one .%s installer in %s\n' "$format" "$package_dir" >&2
    wait_for_enter
    exit 1
fi

printf '\n'
printf '1) Installer folder: '
print_link "file://$(escape_uri "$package_dir")/"
printf '2) Installer: '
print_link "file://$(escape_uri "$1")"
printf 'Ctrl+Click (Cmd+Click on macOS) a link to open the folder or run the installer.\n'
wait_for_enter
