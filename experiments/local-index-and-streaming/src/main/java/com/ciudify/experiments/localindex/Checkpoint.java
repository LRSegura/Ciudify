package com.ciudify.experiments.localindex;

/** Cooperative control point, called between bounded units of work. */
@FunctionalInterface
public interface Checkpoint {
    Checkpoint NONE = observedBytes -> { };

    /** Throws to stop the operation. */
    void reached(long observedBytes) throws Cancelled;

    final class Cancelled extends Exception {
        private static final long serialVersionUID = 1L;

        public Cancelled(String reason) {
            super(reason);
        }
    }

    /** Stops at the first checkpoint after {@code nanos} have elapsed. */
    static Checkpoint deadline(long nanos) {
        long start = System.nanoTime();
        return observed -> {
            if (System.nanoTime() - start >= nanos) {
                throw new Cancelled("deadline");
            }
        };
    }
}
