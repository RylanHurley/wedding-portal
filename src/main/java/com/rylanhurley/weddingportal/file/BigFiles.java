package com.rylanhurley.weddingportal.file;

import java.io.IOException;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.stereotype.Component;

/** Storing a big file takes a lot of memory and the server is small, so they go one at a time. The rest wait their turn. */
@Component
public class BigFiles {

	private final ReentrantLock turn = new ReentrantLock(true);

	public interface Work<T> {
		T run() throws IOException;
	}

	public <T> T inTurn(Work<T> work) throws IOException {
		turn.lock();
		try {
			return work.run();
		}
		finally {
			turn.unlock();
		}
	}
}
