; The installer window is titled "Installer" (owner's wording). Without the DPI line Windows
; stretches the window at display scales above 100%, which blurs its text and icon.
; It and the update text follow the language of Windows, like the launcher.
!macro customHeader
  !ifdef BUILD_UNINSTALLER
    Caption "Installer"
  !else
    Caption "$installerCaption"
  !endif
  ManifestDPIAware true
!macroend

; The one-click template calls this hook just after it opens the animated banner.
!ifndef BUILD_UNINSTALLER
  !include "getProcessInfo.nsh"
  Var pid
  Var installerCaption
  Var updatingText
  !macro customInit
    StrCpy $installerCaption "Installer"
    StrCpy $updatingText "Updating Sapphire…"
    ${Switch} $LANGUAGE
      ${Case} 1034
      ${Case} 3082
        StrCpy $installerCaption "Instalador"
        StrCpy $updatingText "Actualizando Sapphire…"
        ${Break}
      ${Case} 1036
        StrCpy $installerCaption "Installation"
        StrCpy $updatingText "Mise à jour de Sapphire…"
        ${Break}
      ${Case} 1045
        StrCpy $installerCaption "Instalator"
        StrCpy $updatingText "Aktualizowanie Sapphire…"
        ${Break}
      ${Case} 1041
        StrCpy $installerCaption "インストーラー"
        StrCpy $updatingText "Sapphireをアップデート中…"
        ${Break}
      ${Case} 1042
        StrCpy $installerCaption "설치 프로그램"
        StrCpy $updatingText "Sapphire 업데이트 중…"
        ${Break}
      ${Case} 2052
        StrCpy $installerCaption "安装程序"
        StrCpy $updatingText "正在更新Sapphire…"
        ${Break}
    ${EndSwitch}
  !macroend
  !macro customCheckAppRunning
    ${If} ${isUpdated}
    ${AndIfNot} ${Silent}
      FindWindow $0 "#32770" "" $hwndparent
      FindWindow $0 "#32770" "" $hwndparent $0
      GetDlgItem $0 $0 1000
      SendMessage $0 ${WM_SETTEXT} 0 "STR:$updatingText"
    ${EndIf}
    !insertmacro _CHECK_APP_RUNNING
  !macroend
!endif

; The builder keeps a copy of the installer for its own updater, which Sapphire does not use.
!macro customInstall
  Delete "$LOCALAPPDATA\${APP_INSTALLER_STORE_FILE}"
  ${GetParent} "$LOCALAPPDATA\${APP_INSTALLER_STORE_FILE}" $R0
  RMDir "$R0"
!macroend

; The uninstaller must not sit in the install folder, or the emptied folder stays behind.
; The launcher registers sapphire:// links on its first start. The downloaded game files go with
; the launcher; settings, accounts, worlds, screenshots and resource packs stay.
!macro customUnInstall
  SetOutPath $TEMP
  ${ifNot} ${isUpdated}
    DeleteRegKey HKCU "Software\Classes\sapphire"
    RMDir /r "$APPDATA\Sapphire\runtime"
  ${endIf}
!macroend
