package local.wetype.couiglass;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class HostMembersTest {
    @Test public void selectsRenamedMemberByExactSignature() throws Exception {
        assertEquals("renamed", HostMembers.bySignature(Example.class, String.class, boolean.class).getName());
        assertThrows(NoSuchMethodException.class,
                () -> HostMembers.bySignature(Example.class, String.class, int.class));
    }

    @Test public void declinesAmbiguousMembers() {
        assertThrows(NoSuchMethodException.class,
                () -> HostMembers.bySignature(Example.class, String.class, long.class));
    }

    private static final class Example {
        private String renamed(boolean value) { return ""; }
        private int old(boolean value) { return 0; }
        private static String unrelated(boolean value) { return ""; }
        private String first(long value) { return ""; }
        private String second(long value) { return ""; }
    }
}
