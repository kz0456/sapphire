package yt.ren.astatine.compat;

import java.io.File;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.client.render.pipeline.RenderTarget;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import yt.ren.astatine.Native;
import yt.ren.astatine.render.FinalPicture;
import yt.ren.astatine.extension.FramebufferHolder;









public final class DeferredScreenshot {
	/**
	 * What the caller gets while the screenshot waits.
	 *
	 * <p>An empty message rather than null, so adding it to the chat is harmless.
	 */
	public static final Text PENDING = new LiteralText("");

	private static RenderTarget shown;
	private static File gameDir;
	private static String name;
	private static int width;
	private static int height;
	private static RenderTarget target;
	private static ChatGui chat;
	private static boolean pending;
	private static boolean running;

	private DeferredScreenshot() {
	}

	/**
	 * Defers a screenshot until the frame is complete.
	 *
	 * @return Whether it was deferred, in which case the caller gets PENDING and the real message goes to the chat
	 *     later.
	 */
	public static boolean defer(File gameDir, String name, int width, int height, RenderTarget target) {
		if (running || target == null || target != shown) return false;
		if (((FramebufferHolder) target).astatine$framebuffer() == 0L || !Native.directPossible() && !FinalPicture.painted()) return false;
		DeferredScreenshot.gameDir = gameDir;
		DeferredScreenshot.name = name;
		DeferredScreenshot.width = width;
		DeferredScreenshot.height = height;
		DeferredScreenshot.target = target;
		chat = null;
		pending = true;
		return true;
	}

	/**
	 * Sets the chat that the caller would have put the screenshot's message in.
	 */
	public static void announce(ChatGui chat) {
		if (pending) DeferredScreenshot.chat = chat;
	}

	/**
	 * Invoked when the picture is complete and about to be copied over the whole window.
	 */
	public static void frameDrawn(RenderTarget drawn) {
		shown = drawn;
		if (!pending || drawn != target) return;
		// it shows the picture before Color Grading, so wait for a frame that is graded at its end
		if (FinalPicture.painted()) {
			FinalPicture.pause();
			return;
		}
		pending = false;
		ChatGui chat = DeferredScreenshot.chat;
		DeferredScreenshot.chat = null;
		target = null;
		running = true;
		try {
			Text message = Screenshot.take(gameDir, name, width, height, drawn);
			if (chat == null) {
				Minecraft minecraft = Minecraft.getInstance();
				if (minecraft != null && minecraft.gui != null) chat = minecraft.gui.getChat();
			}
			if (chat != null && message != null) chat.addMessage(message);
		} finally {
			running = false;
		}
	}
}
