#!/bin/bash
# Builds the installers from a folder made by "npm run package:linux".
# Run on Linux: package.sh deb|pacman|rpm <Sapphire-linux-x64> <version> <output folder>
set -euo pipefail
umask 022
kind=$1 app=$(realpath "$2") version=$3 out=$(realpath "$4")
here=$(dirname "$(realpath "$0")")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

fill() {
  install -d "$1/opt" "$1/usr/bin"
  cp -r "$app" "$1/opt/Sapphire"
  echo "$kind" > "$1/opt/Sapphire/resources/package-type"
  find "$1/opt/Sapphire" -type d -exec chmod 755 {} +
  find "$1/opt/Sapphire" -type f -exec chmod 644 {} +
  chmod 755 "$1/opt/Sapphire/sapphire" "$1/opt/Sapphire/chrome_crashpad_handler" "$1/opt/Sapphire/chrome-sandbox"
  ln -s /opt/Sapphire/sapphire "$1/usr/bin/sapphire"
  install -Dm644 "$here/sapphire.desktop" "$1/usr/share/applications/sapphire.desktop"
  install -Dm644 "$here/../../assets/sapphire.svg" "$1/usr/share/icons/hicolor/scalable/apps/sapphire.svg"
  install -Dm644 "$here/../../assets/sapphire.png" "$1/usr/share/pixmaps/sapphire.png"
  install -Dm644 "$here/sapphire.metainfo.xml" "$1/usr/share/metainfo/com.sapphireclient.Sapphire.metainfo.xml"
  install -Dm644 "$here/../../../LICENSE" "$1/usr/share/licenses/$2/LICENSE"
  install -Dm644 "$here/../../../NOTICE.md" "$1/usr/share/licenses/$2/NOTICE.md"
}

case $kind in
  deb)
    root=$work/deb
    fill "$root" sapphire
    # Debian keeps licences elsewhere
    install -d "$root/usr/share/doc"
    mv "$root/usr/share/licenses/sapphire" "$root/usr/share/doc/sapphire"
    rmdir "$root/usr/share/licenses"
    mv "$root/usr/share/doc/sapphire/LICENSE" "$root/usr/share/doc/sapphire/copyright"
    install -Dm644 "$here/apparmor" "$root/etc/apparmor.d/sapphire"
    install -d "$root/DEBIAN"
    echo /etc/apparmor.d/sapphire > "$root/DEBIAN/conffiles"
    # the GTK plugin of libdecor cannot draw a title bar for Java games, only the Cairo one can
    cat > "$root/DEBIAN/control" <<END
Package: sapphire
Version: $version
Architecture: amd64
Maintainer: Sapphire <noreply@sapphireclient.com>
Section: games
Priority: optional
Homepage: https://sapphireclient.com
Installed-Size: $(du -sk "$root/opt" | cut -f1)
Depends: libc6 (>= 2.35), libgtk-3-0t64 | libgtk-3-0, libnss3, libgbm1, libasound2t64 | libasound2, libsecret-1-0, libvulkan1, mesa-vulkan-drivers | vulkan-icd, libdecor-0-0, libdecor-0-plugin-1-cairo, libglib2.0-bin, pkexec, xdg-utils, ffmpeg, wl-clipboard, xclip, zenity | kdialog
Recommends: gnome-keyring | kwalletmanager
Description: Minecraft 1.7.10 and 1.8.9 client
END
    cat > "$root/DEBIAN/postinst" <<'END'
#!/bin/sh
set -e
if [ "$1" = configure ] && [ -e /sys/module/apparmor ] && command -v apparmor_parser >/dev/null; then
  # releases before 24.04 do not know this profile and do not need it
  apparmor_parser -r -T /etc/apparmor.d/sapphire 2>/dev/null || true
fi
END
    chmod 755 "$root/DEBIAN/postinst"
    dpkg-deb --root-owner-group -Zxz --build "$root" "$out/sapphire_${version}_amd64.deb"
    ;;
  pacman)
    export app here kind
    declare -f fill > "$work/fill.sh"
    cat > "$work/PKGBUILD" <<END
pkgname=sapphire-launcher
pkgver=$version
pkgrel=1
pkgdesc='Minecraft 1.7.10 and 1.8.9 client'
arch=(x86_64)
url=https://sapphireclient.com
license=(GPL-3.0-or-later)
depends=(gtk3 nss alsa-lib libsecret vulkan-icd-loader vulkan-driver libdecor glib2 polkit xdg-utils ffmpeg wl-clipboard xclip zenity)
optdepends=('kwallet: keeps the sign-in on KDE' 'gnome-keyring: keeps the sign-in on other desktops')
options=(!strip !debug)
package() {
  . "$work/fill.sh"
  fill "\$pkgdir" sapphire-launcher
}
END
    (cd "$work" && PKGDEST=$out makepkg --nodeps --force)
    ;;
  rpm)
    fill "$work/root" sapphire
    # named by file, so that every distribution finds them in its own packages
    cat > "$work/sapphire.spec" <<END
Name: sapphire
Version: $version
Release: 1
Summary: Minecraft 1.7.10 and 1.8.9 client
License: GPL-3.0-or-later
URL: https://sapphireclient.com
AutoReqProv: no
Requires: libc.so.6(GLIBC_2.35)(64bit), libgtk-3.so.0()(64bit), libnss3.so()(64bit), libgbm.so.1()(64bit)
Requires: libasound.so.2()(64bit), libvulkan.so.1()(64bit), libdecor-0.so.0()(64bit)
Requires: xdg-utils, /usr/bin/pkexec, /usr/bin/gio, /usr/bin/ffmpeg, /usr/bin/wl-copy, /usr/bin/xclip, (zenity or kdialog)
Recommends: mesa-vulkan-drivers, openh264
%description
A Vulkan PvP client for Minecraft 1.7.10 and 1.8.9.
%files
/opt/Sapphire
/usr/bin/sapphire
/usr/share/applications/sapphire.desktop
/usr/share/icons/hicolor/scalable/apps/sapphire.svg
/usr/share/pixmaps/sapphire.png
/usr/share/metainfo/com.sapphireclient.Sapphire.metainfo.xml
%license /usr/share/licenses/sapphire
END
    # the program is packed as it is, without stripping it
    rpmbuild -bb --quiet --target x86_64 --buildroot "$work/root" -D "_rpmformat 4" -D "_topdir $work/rpm" -D "_rpmdir $work" \
      -D "_build_id_links none" -D "debug_package %{nil}" -D "__os_install_post %{nil}" -D "_binary_payload w19.zstdio" \
      "$work/sapphire.spec"
    mv "$work/x86_64/sapphire-$version-1.x86_64.rpm" "$out/"
    ;;
  *) echo "deb, pacman or rpm" >&2; exit 1 ;;
esac
