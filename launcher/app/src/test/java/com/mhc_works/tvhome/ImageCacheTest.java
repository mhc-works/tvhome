package com.mhc_works.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ImageCacheTest {
    @Test public void aFailedPictureIsAskedForAgainAfterTheWait() {
        assertTrue(ImageCache.mayAskAgain(null, 5_000));
        assertFalse(ImageCache.mayAskAgain(5_000L, 5_000 + ImageCache.RETRY_MS - 1));
        assertTrue(ImageCache.mayAskAgain(5_000L, 5_000 + ImageCache.RETRY_MS));
    }
}
