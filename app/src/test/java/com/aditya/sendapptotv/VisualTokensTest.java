package com.aditya.sendapptotv;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
public class VisualTokensTest {
    @Test public void typographyUsesFourSizes() {
        assertEquals(12, VisualTokens.textSize(13));
        assertEquals(16, VisualTokens.textSize(16));
        assertEquals(20, VisualTokens.textSize(19));
        assertEquals(24, VisualTokens.textSize(22));
        for (int size : new int[]{12,16,20,24}) assertEquals(size,VisualTokens.textSize(size));
    }
}
