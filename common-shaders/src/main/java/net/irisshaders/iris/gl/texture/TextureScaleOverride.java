package net.irisshaders.iris.gl.texture;

public class TextureScaleOverride {
	public final boolean isXRelative, isYRelative;
	public float relativeX, relativeY;
	public int sizeX, sizeY;

	public TextureScaleOverride(String xValue, String yValue) {
		if (xValue.contains(".")) {
			this.relativeX = Float.parseFloat(xValue);
			this.isXRelative = true;
		} else {
			this.sizeX = Integer.parseInt(xValue);
			this.isXRelative = false;
		}

		if (yValue.contains(".")) {
			this.relativeY = Float.parseFloat(yValue);
			this.isYRelative = true;
		} else {
			this.sizeY = Integer.parseInt(yValue);
			this.isYRelative = false;
		}
	}

	public int getX(int originalX) {
		return Math.max(1, isXRelative ? (int) (originalX * relativeX) : sizeX);
	}

	public int getY(int originalY) {
		return Math.max(1, isYRelative ? (int) (originalY * relativeY) : sizeY);
	}
}
