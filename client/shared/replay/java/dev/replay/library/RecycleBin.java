package dev.replay.library;

import com.sun.jna.Callback;
import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.ptr.PointerByReference;
import dev.replay.api.ReplayError;
import dev.replay.format.FormatException;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Deletes files in a way that lets the player get them back.
 *
 * <p>Windows deletes a file for good without asking if a drive has no recycle bin or the file is too large for it. It
 * tells a listener just before, which then stops it.
 */
public final class RecycleBin implements Bin {
  private static final String FILE_OPERATION = "3ad05575-8857-4850-9277-11b85bdb8e09", I_FILE_OPERATION = "947aab5f-0a5c-4c13-b4d6-4bf7836fc9f8",
      I_SHELL_ITEM = "43826d1e-e718-42ee-bc55-a1e261c37bfe";

  /**
   * Allows undo, asks no questions, shows no window or error messages, stops at the first problem and deletes into the
   * recycle bin.
   */
  private static final int FLAGS = 0x40 | 0x10 | 0x4 | 0x400 | 0x100000 | 0x80000;
  private static final int INTO_BIN = 0x80, ABORT = 0x80004005;

  /**
   * The positions of the methods in the table of IFileOperation.
   */
  private static final int RELEASE = 2, SET_FLAGS = 5, DELETE_ITEM = 18, PERFORM = 21;

  public interface Any extends Callback {
    int call(Pointer self);
  }

  public interface Query extends Callback {
    int call(Pointer self, Pointer id, Pointer out);
  }

  public interface BeforeDelete extends Callback {
    int call(Pointer self, int flags, Pointer item);
  }

  /**
   * The method table of an IFileOperationProgressSink.
   */
  public static class Listener extends Structure {
    public Query query;
    public Any retain, release, start, finish, beforeRename, afterRename, beforeMove, afterMove, beforeCopy, afterCopy;
    public BeforeDelete beforeDelete;
    public Any afterDelete, beforeNew, afterNew, progress, reset, pause, resume;
  }

  /**
   * Kept referenced while Windows calls it.
   */
  private Listener table;

  @Override
  public void delete(Path file) throws IOException {
    if (!Files.exists(file)) return;
    boolean refused;
    try {
      refused = !(Platform.isWindows() ? recycle(file.toAbsolutePath().toString()) : trash(file));
    } catch (RuntimeException | LinkageError e) {
      // there is no recycle bin on this system
      refused = true;
    }
    if (!Files.exists(file)) return;
    if (refused) throw new FormatException(ReplayError.Code.NO_BIN, file.getFileName().toString(), 0);
    throw new IOException("The system did not delete " + file.getFileName());
  }

  /**
   * Move a file to the trash of a Linux desktop.
   *
   * @return Whether it was moved. The file still exists otherwise, for example on a drive without a trash.
   */
  private static boolean trash(Path file) throws IOException {
    File nowhere = new File("/dev/null");
    Process process = new ProcessBuilder("gio", "trash", "--", file.toAbsolutePath().toString()).redirectOutput(nowhere).redirectError(nowhere).start();
    try {
      if (process.waitFor(20, TimeUnit.SECONDS)) return process.exitValue() == 0;
      process.destroy();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    return false;
  }

  /**
   * Move a file to the recycle bin.
   *
   * @return Whether it was moved. The file still exists otherwise.
   */
  private boolean recycle(String file) {
    if (Native.POINTER_SIZE != 8) return false;
    boolean[] refused = {false};
    Listener table = this.table = new Listener();
    table.query = (self, id, out) -> {
      out.setPointer(0, self);
      return 0;
    };
    table.beforeDelete = (self, flags, item) -> {
      if ((flags & INTO_BIN) != 0) return 0;
      refused[0] = true;
      return ABORT;
    };
    table.retain = table.release = table.start = table.finish = table.beforeRename = table.afterRename = table.beforeMove = table.afterMove
        = table.beforeCopy = table.afterCopy = table.afterDelete = table.beforeNew = table.afterNew = table.progress = table.reset
        = table.pause = table.resume = self -> 0;
    table.write();
    Memory listener = new Memory(8);
    listener.setPointer(0, table.getPointer());

    int entered = Function.getFunction("ole32", "CoInitializeEx").invokeInt(new Object[] {null, 2});
    Pointer operation = null, item = null;
    try {
      PointerByReference out = new PointerByReference();
      if (Function.getFunction("ole32", "CoCreateInstance").invokeInt(new Object[] {id(FILE_OPERATION), null, 1, id(I_FILE_OPERATION), out}) < 0) return false;
      operation = out.getValue();
      if (Function.getFunction("shell32", "SHCreateItemFromParsingName").invokeInt(new Object[] {new WString(file), null, id(I_SHELL_ITEM), out}) < 0) return false;
      item = out.getValue();
      call(operation, SET_FLAGS, FLAGS);
      if (call(operation, DELETE_ITEM, item, listener) >= 0) call(operation, PERFORM);
      return !refused[0];
    } finally {
      if (item != null) call(item, RELEASE);
      if (operation != null) call(operation, RELEASE);
      if (entered >= 0) Function.getFunction("ole32", "CoUninitialize").invoke(new Object[0]);
    }
  }

  private static int call(Pointer object, int method, Object... values) {
    Object[] all = new Object[values.length + 1];
    all[0] = object;
    System.arraycopy(values, 0, all, 1, values.length);
    return Function.getFunction(object.getPointer(0).getPointer(method * 8)).invokeInt(all);
  }

  private static Memory id(String text) {
    String hex = text.replace("-", "");
    Memory id = new Memory(16);
    id.setInt(0, (int) Long.parseLong(hex.substring(0, 8), 16));
    id.setShort(4, (short) Integer.parseInt(hex.substring(8, 12), 16));
    id.setShort(6, (short) Integer.parseInt(hex.substring(12, 16), 16));
    for (int i = 0; i < 8; i++) id.setByte(8 + i, (byte) Integer.parseInt(hex.substring(16 + 2 * i, 18 + 2 * i), 16));
    return id;
  }
}
