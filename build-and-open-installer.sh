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

sync_sources() {
    if ! command -v git >/dev/null 2>&1; then
        printf '%s\n' 'Git is required to update the checkout before building.' >&2
        return 1
    fi

    printf '%s\n' 'Updating the checkout with git pull...'
    if git pull; then
        return 0
    fi

    printf '\n%s\n' 'git pull failed.' >&2
    merge_head=$(git rev-parse --git-path MERGE_HEAD 2>/dev/null || true)
    if [ -n "$merge_head" ] && [ -f "$merge_head" ]; then
        git merge --abort >/dev/null 2>&1 || true
        printf '%s\n' 'The merge was aborted because of conflicts.' >&2
        printf '%s\n' 'Resolve the conflicts on the current branch and run this script again.' >&2
        return 1
    fi

    git rebase --abort >/dev/null 2>&1 || true
    printf '%s\n' 'The checkout could not be updated.' >&2
    return 1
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

if ! sync_sources; then
    wait_for_enter
    exit 1
fi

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
