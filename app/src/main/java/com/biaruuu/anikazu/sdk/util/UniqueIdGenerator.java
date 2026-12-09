package com.biaruuu.anikazu.sdk.util;

import java.util.concurrent.atomic.AtomicLong;

public class UniqueIdGenerator {
	private final AtomicLong counter = new AtomicLong();

	public long getLong() {
		return counter.incrementAndGet();
	}

	public int getInteger() {
		return (int) counter.incrementAndGet();
	}

	public void clear() {
		counter.set(0);
	}
}
