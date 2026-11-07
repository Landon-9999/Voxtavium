package net.irisshaders.iris.targets;

import java.util.function.BooleanSupplier;

import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import org.lwjgl.opengl.GL30C;

public class ParityFramebuffer extends GlFramebuffer {
	private final BooleanSupplier oddParity;
	private GlFramebuffer odd;
	private boolean depthAttachmentBypass;

	ParityFramebuffer(BooleanSupplier oddParity) {
		this.oddParity = oddParity;
	}

	GlFramebuffer createOddVariant() {
		if (odd != null) {
			throw new IllegalStateException("Framebuffer already has an odd parity variant");
		}

		odd = new GlFramebuffer();
		int depthTexture = getDepthAttachment();
		int stencilTexture = getStencilAttachment();
		if (stencilTexture != 0 && (stencilTexture != depthTexture || depthAttachmentBypass)) {
			odd.addDepthAttachment(stencilTexture);
		}

		if (depthTexture != 0 || stencilTexture != 0) {
			if (depthAttachmentBypass) {
				odd.addDepthAttachmentBypass(depthTexture);
			} else {
				odd.addDepthAttachment(depthTexture);
			}
		}

		return odd;
	}

	boolean hasOddVariant() {
		return odd != null;
	}

	private boolean isOdd() {
		return odd != null && oddParity.getAsBoolean();
	}

	@Override
	public void addDepthAttachment(int texture) {
		super.addDepthAttachment(texture);
		depthAttachmentBypass = false;

		if (odd != null) {
			odd.addDepthAttachment(texture);
		}
	}

	@Override
	public void addDepthAttachmentBypass(int texture) {
		super.addDepthAttachmentBypass(texture);
		depthAttachmentBypass = true;

		if (odd != null) {
			odd.addDepthAttachmentBypass(texture);
		}
	}

	@Override
	public void noDrawBuffers() {
		super.noDrawBuffers();
		if (odd != null) {
			odd.noDrawBuffers();
		}
	}

	@Override
	public void drawBuffers(int[] buffers) {
		super.drawBuffers(buffers);
		if (odd != null) {
			odd.drawBuffers(buffers);
		}
	}

	@Override
	public void readBuffer(int buffer) {
		super.readBuffer(buffer);
		if (odd != null) {
			odd.readBuffer(buffer);
		}
	}

	@Override
	public int getColorAttachment(int index) {
		return isOdd() ? odd.getColorAttachment(index) : super.getColorAttachment(index);
	}

	@Override
	public void bind() {
		if (isOdd()) {
			odd.bind();
		} else {
			super.bind();
		}
	}

	@Override
	public void bindAsReadBuffer() {
		if (isOdd()) {
			odd.bindAsReadBuffer();
		} else {
			super.bindAsReadBuffer();
		}
	}

	@Override
	public void bindAsDrawBuffer() {
		if (isOdd()) {
			odd.bindAsDrawBuffer();
		} else {
			super.bindAsDrawBuffer();
		}
	}

	@Override
	public int getId() {
		return isOdd() ? odd.getId() : super.getId();
	}

	@Override
	public int getStatus() {
		int evenStatus = super.getStatus();
		int oddStatus = odd == null ? GL30C.GL_FRAMEBUFFER_COMPLETE : odd.getStatus();
		return evenStatus == GL30C.GL_FRAMEBUFFER_COMPLETE ? oddStatus : evenStatus;
	}

	@Override
	protected void destroyInternal() {
		super.destroyInternal();

		if (odd != null) {
			odd.delete();
			odd = null;
		}
	}
}
