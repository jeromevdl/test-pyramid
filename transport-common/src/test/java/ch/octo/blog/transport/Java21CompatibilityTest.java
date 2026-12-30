package ch.octo.blog.transport;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class Java21CompatibilityTest {

    @Test
    public void testRuntimeShouldUseJava21() {
        assertEquals(21, Runtime.version().feature());
    }
}
