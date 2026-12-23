package com.rylanhurley.weddingportal.site;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Iterator;
import java.util.Optional;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;

/**
 * Makes a photo ready for the public website: small enough to load fast, turned the right way up, and saved fresh so
 * the place it was taken and everything else hidden in the original is gone.
 */
final class Photo {

	static final int LONGEST_SIDE = 1600;
	private static final long MOST_PIXELS = 120_000_000;

	private Photo() {
	}

	/** Empty if it isn't a photo this can read. */
	static Optional<byte[]> forTheWeb(byte[] original) {
		try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext()) {
				return Optional.empty();
			}
			ImageReader reader = readers.next();
			try {
				reader.setInput(input, true, true);
				long width = reader.getWidth(0);
				long height = reader.getHeight(0);
				if (width * height > MOST_PIXELS) {
					return Optional.empty();
				}
				// Skips rows and columns while reading. A whole phone photo unpacked would fill the server's memory.
				ImageReadParam smaller = reader.getDefaultReadParam();
				int skip = (int) Math.max(1, Math.max(width, height) / (LONGEST_SIDE * 3 / 2));
				smaller.setSourceSubsampling(skip, skip, 0, 0);
				return Optional.of(jpeg(resizeAndTurn(reader.read(0, smaller), turn(original))));
			}
			finally {
				reader.dispose();
			}
		}
		catch (IOException | RuntimeException e) {
			return Optional.empty();
		}
	}

	/** Every new pixel is the average of the ones it replaces, which keeps small photos sharp without jagged edges. */
	private static BufferedImage resizeAndTurn(BufferedImage from, int turn) {
		double scale = Math.max(1, Math.max(from.getWidth(), from.getHeight()) / (double) LONGEST_SIDE);
		int width = (int) Math.max(1, Math.round(from.getWidth() / scale));
		int height = (int) Math.max(1, Math.round(from.getHeight() / scale));
		boolean sideways = turn >= 5;
		BufferedImage to = new BufferedImage(sideways ? height : width, sideways ? width : height,
				BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int color = average(from, x * from.getWidth() / width, (x + 1) * from.getWidth() / width,
						y * from.getHeight() / height, (y + 1) * from.getHeight() / height);
				int right = width - 1 - x;
				int bottom = height - 1 - y;
				switch (turn) {
					case 2 -> to.setRGB(right, y, color);
					case 3 -> to.setRGB(right, bottom, color);
					case 4 -> to.setRGB(x, bottom, color);
					case 5 -> to.setRGB(y, x, color);
					case 6 -> to.setRGB(bottom, x, color);
					case 7 -> to.setRGB(bottom, right, color);
					case 8 -> to.setRGB(y, right, color);
					default -> to.setRGB(x, y, color);
				}
			}
		}
		return to;
	}

	/** See-through parts become white. */
	private static int average(BufferedImage from, int left, int right, int top, int bottom) {
		long red = 0;
		long green = 0;
		long blue = 0;
		int count = 0;
		for (int y = top; y < Math.max(bottom, top + 1); y++) {
			for (int x = left; x < Math.max(right, left + 1); x++) {
				int color = from.getRGB(x, y);
				int solid = color >>> 24;
				int white = 255 * (255 - solid);
				red += ((color >> 16 & 0xff) * solid + white) / 255;
				green += ((color >> 8 & 0xff) * solid + white) / 255;
				blue += ((color & 0xff) * solid + white) / 255;
				count++;
			}
		}
		return (int) (red / count) << 16 | (int) (green / count) << 8 | (int) (blue / count);
	}

	private static byte[] jpeg(BufferedImage image) throws IOException {
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		var bytes = new ByteArrayOutputStream();
		try (var output = ImageIO.createImageOutputStream(bytes)) {
			ImageWriteParam quality = writer.getDefaultWriteParam();
			quality.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			quality.setCompressionQuality(.84f);
			writer.setOutput(output);
			writer.write(null, new IIOImage(image, null, null), quality);
		}
		finally {
			writer.dispose();
		}
		return bytes.toByteArray();
	}

	/**
	 * Phones save sideways photos as they are, plus a note (1 to 8) that says how to turn them. Walks the JPEG's parts
	 * to the one named Exif, then its list of notes to number 0x0112. Returns 1, leave it alone, if there is none.
	 */
	static int turn(byte[] jpeg) {
		try {
			ByteBuffer file = ByteBuffer.wrap(jpeg);
			if (file.getShort(0) != (short) 0xffd8) {
				return 1;
			}
			int at = 2;
			while (file.get(at) == (byte) 0xff && file.get(at + 1) != (byte) 0xda) {
				int length = file.getShort(at + 2) & 0xffff;
				if (file.get(at + 1) == (byte) 0xe1 && file.getInt(at + 4) == 0x45786966) {
					ByteBuffer notes = file.slice(at + 10, length - 8);
					notes.order(notes.getShort(0) == 0x4949 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
					int list = notes.getInt(4);
					int count = notes.getShort(list) & 0xffff;
					for (int i = 0; i < count; i++) {
						int note = list + 2 + i * 12;
						if (notes.getShort(note) == 0x0112) {
							int turn = notes.getShort(note + 8);
							return turn >= 1 && turn <= 8 ? turn : 1;
						}
					}
					return 1;
				}
				at += 2 + length;
			}
		}
		catch (IndexOutOfBoundsException e) {
			// Cut off or made up. The photo itself may still be fine.
		}
		return 1;
	}
}
