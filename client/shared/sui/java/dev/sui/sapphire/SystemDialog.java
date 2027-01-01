package dev.sui.sapphire;

import java.io.IOException;
import java.util.Base64;
import java.util.Map;

/**
 * What the PowerShell scripts that open a window of Windows have in common.
 */
public final class SystemDialog {
  /**
   * The start of a script, which makes {@code $o} to own the dialog.
   *
   * <p>This is a window without a size, so that the dialog opens in front of the game. The dialog takes its icon.
   */
  public static final String OWNER = "$ErrorActionPreference='Stop'; [Console]::OutputEncoding=[Text.Encoding]::UTF8; "
      + "Add-Type -AssemblyName System.Windows.Forms; $o=New-Object Windows.Forms.Form -Property "
      + "@{TopMost=$true;ShowInTaskbar=$false;Opacity=0;WindowState='Minimized'}; if ($env:SAPPHIRE_ICON) {$o.Icon=New-Object Drawing.Icon "
      + "(New-Object IO.MemoryStream(,[Convert]::FromBase64String($env:SAPPHIRE_ICON)))}; $o.Show(); $o.Activate(); ";

  private SystemDialog() {}

  /**
   * Add the icon to the environment of a script.
   */
  public static void icon(Map<String, String> environment) {
    try {
      environment.put("SAPPHIRE_ICON", Base64.getEncoder().encodeToString(WindowIcon.ico()));
    } catch (IOException | RuntimeException error) {
      dev.sui.Sui.reportOnce("dialog icon", error);
    }
  }
}
