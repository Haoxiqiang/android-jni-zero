// Copyright 2026 The Chromium Authors
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

package org.jni_zero;

import org.jni_zero.JniZero.SafePointersTracker;
import org.jni_zero.internal.Nullable;

/**
 * Implementation of {@link JniUniquePtr} representing an owned C++ object.
 *
 * <p>Access to {@link #getNativePtr()} is provided via {@link JniPtrInner} for JNI Zero generated
 * glue code.
 */
class JniUniquePtrImpl<T extends JniTypeToken> implements JniUniquePtr<T>, JniPtrInner<T> {
    private final long mDeleter;
    private final @Nullable SafePointersTracker mTracker;
    private long mNativePointer;

    @CalledByNativeUnchecked
    JniUniquePtrImpl(long nativePointer, long deleter) {
        assert nativePointer != 0;
        mDeleter = deleter;
        mTracker = JniZero.createSafePointersTracker(this);
        mNativePointer = nativePointer;
    }

    @Override
    public long getNativePtr() {
        if (mNativePointer == 0) {
            throw new IllegalStateException(
                    "Safe JNI Pointer violation: Attempted to access a JniUniquePtr after it was"
                            + " destroyed.");
        }
        return mNativePointer;
    }

    @CalledByNativeUnchecked
    void abandonTransfer() {
        long ptr = mNativePointer;
        mNativePointer = 0;
        if (ptr != 0 && mTracker != null) {
            mTracker.destroy();
        }
    }

    @Override
    public void destroy() {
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
            if (mDeleter != 0) {
                CommonApisJni.get().deleteDeleterBasePtr(ptr, mDeleter);
            }
        }
    }
}
