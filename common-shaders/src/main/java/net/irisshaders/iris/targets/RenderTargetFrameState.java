package net.irisshaders.iris.targets;

import com.google.common.collect.ImmutableSet;
import it.unimi.dsi.fastutil.ints.IntArrayList;

import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

final class RenderTargetFrameState {
    private ImmutableSet<Integer> parityTargets = ImmutableSet.of();
    private int[] retainedTargets = new int[0];
    private boolean oddParity;
    private boolean frameStarted;

    void configure(ImmutableSet<Integer> flippedTargets, IntPredicate shouldClear) {
        ImmutableSet.Builder<Integer> parityTargets = ImmutableSet.builder();
        IntArrayList retainedTargets = new IntArrayList();
        for (int target : flippedTargets) {
            if (shouldClear.test(target)) {
                parityTargets.add(target);
            } else {
                retainedTargets.add(target);
            }
        }
        this.parityTargets = parityTargets.build();
        this.retainedTargets = retainedTargets.toIntArray();
    }

    ImmutableSet<Integer> getParityTargets() {
        return parityTargets;
    }

    boolean hasRetainedTargets() {
        return retainedTargets.length != 0;
    }

    void advanceFrame() {
        if (frameStarted) {
            oddParity = !oddParity;
        } else {
            frameStarted = true;
        }
    }

    boolean isOddParity() {
        return oddParity;
    }

    void copyRetainedTargets(IntConsumer copy) {
        for (int target : retainedTargets) {
            copy.accept(target);
        }
    }
}
