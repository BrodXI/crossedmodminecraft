package com.branrod.crossednomad.util;

/** Invocation-scoped scratch on the exact vanilla node maker, never a route/terrain cache. */
public interface CrossedNativePathScratch {
	boolean crossedNomad$beginProbeScratch();
	void crossedNomad$endProbeScratch();
}
