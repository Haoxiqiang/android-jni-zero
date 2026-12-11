// Copyright 2026 The Chromium Authors
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

package org.jni_zero;

import org.jni_zero.JniZero.SafePointersTracker;
import org.jni_zero.internal.Nullable;

/**
 * Internal implementation of {@link JniRawPtr}.
 *
 * <p>Enforces explicit lifecycle tracking and safe pointer invalidation.
 */
class JniRawPtrImpl<T extends JniTypeToken> implements JniRawPtr<T>, JniPtrInner<T> {
    private final @Nullable SafePointersTracker mTracker;
    private final boolean mReleaseNative;
    private long mNativePointer;

    @CalledByNativeUnchecked
    JniRawPtrImpl(long nativePointer, boolean releaseNative) {
        assert nativePointer != 0;
        mReleaseNative = releaseNative;
        mTracker = JniZero.createSafePointersTracker(this);
        mNativePointer = nativePointer;
    }

    @Override
    public long getNativePtr() {
        if (mNativePointer == 0) {
            throw new IllegalStateException(
                    "Safe JNI Pointer violation: Attempted to use a JniRawPtr after it has"
                            + " already been released.");
        }
        return mNativePointer;
    }

    @Override
    @CalledByNativeUnchecked
    public void release() {
        long ptr = mNativePointer;
        if (ptr == 0) {
            return;
        }
        mNativePointer = 0;
        try {
            if (mTracker != null) {
                mTracker.destroy();
            }
        } finally {
            if (mReleaseNative) {
                CommonApisJni.get().releaseRawPtr(ptr);
            }
        }
    }
}
