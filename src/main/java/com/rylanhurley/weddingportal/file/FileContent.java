package com.rylanhurley.weddingportal.file;

import java.io.IOException;
import java.io.InputStream;
import java.util.function.IntFunction;

/** Reads a stored file one piece at a time, so big files don't fill the server's memory. */
class FileContent extends InputStream {

	static final int PIECE = 512 * 1024;

	private final long size;
	private final IntFunction<byte[]> readPieceFrom;
	private byte[] piece = {};
	private int next;
	private int done;

	/** The function gets how many bytes to skip and returns null if the file was replaced or deleted meanwhile. */
	FileContent(long size, IntFunction<byte[]> readPieceFrom) {
		this.size = size;
		this.readPieceFrom = readPieceFrom;
	}

	@Override
	public int read() throws IOException {
		return hasMore() ? piece[next++] & 0xff : -1;
	}

	@Override
	public int read(byte[] target, int from, int length) throws IOException {
		if (length == 0) {
			return 0;
		}
		if (!hasMore()) {
			return -1;
		}
		int count = Math.min(length, piece.length - next);
		System.arraycopy(piece, next, target, from, count);
		next += count;
		return count;
	}

	private boolean hasMore() throws IOException {
		if (next == piece.length && done < size) {
			piece = readPieceFrom.apply(done);
			if (piece == null || piece.length == 0) {
				piece = new byte[0];
				next = 0;
				throw new IOException("The file changed while it was being read");
			}
			done += piece.length;
			next = 0;
		}
		return next < piece.length;
	}
}
