package com.branrod.crossednomad.gametest;

/** Observes actual production shared-yield branch calls, even without a pending task. */
public interface SharedWaitObserver {
    long crossedNomad$yieldCount();
}
