package pt.molduratv;

import android.media.AudioManager;
import java.util.*;
import java.util.function.IntConsumer;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Music of another app pauses for the videos that are heard and returns with the photographs. */
public class BackgroundMusicTest {
    private static final class Line implements SoundTurn.Line {
        boolean grant=true; int requests,abandons; IntConsumer changes;
        @Override public boolean request(IntConsumer changes) { requests++; this.changes=changes; return grant; }
        @Override public void abandon() { abandons++; }
    }
    private final Line line=new Line();
    private final List<Boolean> notices=new ArrayList<>();
    private final SoundTurn sound=new SoundTurn(line,notices::add);

    @Test public void theSoundIsAskedOnceAndGivenBackOnce() {
        assertFalse(sound.held()); sound.give(); assertEquals("nothing to give back",0,line.abandons);
        assertTrue(sound.take()); assertTrue(sound.take()); assertTrue(sound.held()); assertEquals(1,line.requests);
        sound.give(); sound.give(); assertFalse(sound.held()); assertEquals(1,line.abandons);
        assertTrue(sound.take()); assertEquals("a new video asks again",2,line.requests);
    }
    @Test public void aBriefInterruptionWaitsAndThenContinues() {
        sound.take(); line.changes.accept(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        assertTrue(sound.waiting()); assertTrue(sound.held()); assertEquals(Collections.singletonList(false),notices);
        line.changes.accept(AudioManager.AUDIOFOCUS_GAIN);
        assertFalse(sound.waiting()); assertEquals(Arrays.asList(false,false),notices); assertEquals(0,line.abandons);
    }
    @Test public void aLowerVolumeRequestChangesNothing() {
        sound.take(); line.changes.accept(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        assertFalse(sound.waiting()); assertTrue(sound.held()); assertTrue(notices.isEmpty());
    }
    @Test public void anotherAppTakingTheSoundEndsTheTurn() {
        sound.take(); line.changes.accept(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT); line.changes.accept(AudioManager.AUDIOFOCUS_LOSS);
        assertFalse(sound.held()); assertFalse(sound.waiting()); assertEquals(Arrays.asList(false,true),notices); assertEquals(1,line.abandons);
        assertTrue("the user may ask for it again",sound.take()); assertEquals(2,line.requests);
    }
    @Test public void aRefusedRequestIsNotHeld() {
        line.grant=false; assertFalse(sound.take()); assertFalse(sound.held());
        sound.give(); assertEquals(0,line.abandons); assertTrue(notices.isEmpty());
    }
    @Test public void noticesThatArriveAfterGivingBackAreIgnored() {
        sound.take(); IntConsumer old=line.changes; sound.give();
        old.accept(AudioManager.AUDIOFOCUS_LOSS); old.accept(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        assertTrue(notices.isEmpty()); assertFalse(sound.waiting()); assertEquals(1,line.abandons);
        sound.take(); old.accept(AudioManager.AUDIOFOCUS_LOSS);
        assertTrue("a notice of the previous turn does not end the new one",sound.held()); assertTrue(notices.isEmpty());
    }
    @Test public void schemaElevenKeepsTheOptionAndOlderBackupsLeaveItOff() throws Exception {
        SettingsBackup.Data data=new SettingsBackup.Data(Collections.emptyList(),60,0,false,false,true,true,0,0,PlaybackFilter.all(),2,0,true,0,PhotoSlides.PHOTO_AUTOMATIC,true);
        JSONObject saved=new JSONObject(SettingsBackup.encode(data));
        assertEquals(13,saved.getInt("schemaVersion")); assertTrue(SettingsBackup.decode(saved.toString()).music);
        JSONObject old=new JSONObject(saved.toString()).put("schemaVersion",10); old.getJSONObject("options").remove("backgroundMusic");
        assertFalse(SettingsBackup.decode(old.toString()).music);
        assertFalse(new SettingsBackup.Data(Collections.emptyList(),60,0,false,false,true).music);
        JSONObject missing=new JSONObject(saved.toString()); missing.getJSONObject("options").remove("backgroundMusic");
        try { SettingsBackup.decode(missing.toString()); fail("schema 11 requires the option"); } catch(org.json.JSONException | IllegalArgumentException expected) { }
        JSONObject wrong=new JSONObject(saved.toString()); wrong.getJSONObject("options").put("backgroundMusic","yes");
        try { SettingsBackup.decode(wrong.toString()); fail("the option is true or false"); } catch(IllegalArgumentException expected) { }
        JSONObject future=new JSONObject(saved.toString()).put("schemaVersion",14);
        try { SettingsBackup.decode(future.toString()); fail("unknown versions are refused"); } catch(IllegalArgumentException expected) { }
    }
}
