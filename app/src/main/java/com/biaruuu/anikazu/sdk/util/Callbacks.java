package com.biaruuu.anikazu.sdk.util;

/**
 * Small functional interfaces. They were a part of the AwerySdk library which is no longer available.
 */
public final class Callbacks {
	private Callbacks() {}

	public interface Callback0 { void run(); }
	public interface Callback1<A> { void run(A a); }
	public interface Callback2<A, B> { void run(A a, B b); }

	public interface Result0<R> { R run(); }
	public interface Result1<R, A> { R run(A a); }
	public interface Result2<R, A, B> { R run(A a, B b); }

	/** Receives either a result or an error. */
	public interface Errorable<A, E extends Throwable> { void onResult(A result, E error); }
}
