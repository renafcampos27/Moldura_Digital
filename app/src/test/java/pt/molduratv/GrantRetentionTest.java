package pt.molduratv;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class GrantRetentionTest {
    private static String storage(String id) { return "content://com.android.externalstorage.documents/tree/"+id; }
    @Test public void parentAndVolumeGrantRemainForSelectedChild() {
        assertTrue(GrantRetention.needed(storage("primary%3ADCIM"),List.of(storage("primary%3ADCIM%2FTrips"))));
        assertTrue(GrantRetention.needed(storage("primary%3A"),List.of(storage("primary%3ADCIM"))));
        assertTrue(GrantRetention.needed(storage("primary%3ADCIM"),List.of(storage("primary%3ADCIM"))));
    }
    @Test public void unrelatedRemovedRootCanReleaseItsGrant() {
        assertFalse(GrantRetention.needed(storage("primary%3ADCIM"),List.of(storage("primary%3APictures"))));
        assertFalse(GrantRetention.needed(storage("primary%3ADCIM"),List.of("file:///storage/emulated/0/DCIM")));
        assertFalse(GrantRetention.needed(storage("primary%3ADCIM"),Collections.emptyList()));
    }
    @Test public void pathsHaveSegmentAndVolumeBoundaries() {
        assertFalse(GrantRetention.mayCover(storage("primary%3ADCIM"),storage("primary%3ADCIM2")));
        assertFalse(GrantRetention.mayCover(storage("primary%3A"),storage("USB%3ADCIM")));
        assertTrue(GrantRetention.mayCover(storage("primary%3AA+B"),storage("primary%3AA%2BB%2FTrips")));
    }
    @Test public void opaqueProviderAncestryIsNotGuessed() {
        assertTrue(GrantRetention.needed("content://cloud/tree/opaque-1",List.of("content://cloud/tree/opaque-2")));
        assertFalse(GrantRetention.needed("content://cloud/tree/opaque-1",List.of("content://other/tree/opaque-2")));
    }
}
