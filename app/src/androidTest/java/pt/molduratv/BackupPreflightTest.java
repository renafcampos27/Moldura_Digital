package pt.molduratv;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
@androidx.media3.common.util.UnstableApi
public class BackupPreflightTest {
    private static final Uri FILE=Uri.parse("content://pt.molduratv.test.fixtures/document/backup.json");
    private Context context;
    private Map<String,?> original;
    @Before public void setup() {
        context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferences prefs=context.getSharedPreferences("collection",0); original=new HashMap<>(prefs.getAll());
        prefs.edit().clear().putString("roots","[]").commit();
    }
    @After public void restore() {
        SharedPreferences.Editor edit=context.getSharedPreferences("collection",0).edit().clear();
        for(Map.Entry<String,?> entry:original.entrySet()) {
            Object value=entry.getValue();
            if(value instanceof String) edit.putString(entry.getKey(),(String)value);
            else if(value instanceof Integer) edit.putInt(entry.getKey(),(Integer)value);
            else if(value instanceof Boolean) edit.putBoolean(entry.getKey(),(Boolean)value);
            else if(value instanceof Long) edit.putLong(entry.getKey(),(Long)value);
        }
        edit.commit();
    }
    private static Object field(MainActivity activity,String name) {
        try { Field value=MainActivity.class.getDeclaredField(name); value.setAccessible(true); return value.get(activity); }
        catch(ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private void idle(ActivityScenario<MainActivity> scenario) throws Exception {
        long deadline=System.currentTimeMillis()+30000; AtomicBoolean idle=new AtomicBoolean();
        while(System.currentTimeMillis()<deadline) {
            scenario.onActivity(activity->idle.set(!(boolean)field(activity,"bootstrapping") && !(boolean)field(activity,"scanning") && !(boolean)field(activity,"backupBusy")));
            if(idle.get()) return; Thread.sleep(50);
        }
        fail("Operation did not finish");
    }
    @Test public void oversizedConfigurationNeverTruncatesExistingSafDocument() throws Exception {
        byte[] sentinel="existing backup must remain".getBytes(StandardCharsets.UTF_8);
        try(OutputStream output=context.getContentResolver().openOutputStream(FILE,"wt")) { assertNotNull(output); output.write(sentinel); }
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)) {
            idle(scenario);
            scenario.onActivity(activity-> {
                AppSettings settings=(AppSettings)field(activity,"settings"); settings.roots.clear();
                char[] name=new char[2200]; Arrays.fill(name,'x'); String longName=new String(name);
                for(int i=0;i<512;i++) settings.roots.add("file:///"+longName+i);
                ((BackupController)field(activity,"backups")).onResult(40,Activity.RESULT_OK,new Intent().setData(FILE));
            });
            idle(scenario);
            try(InputStream input=context.getContentResolver().openInputStream(FILE)) {
                assertNotNull(input); ByteArrayOutputStream output=new ByteArrayOutputStream();
                byte[] buffer=new byte[256]; int count;
                while((count=input.read(buffer))!=-1) output.write(buffer,0,count);
                assertArrayEquals(sentinel,output.toByteArray());
            }
        }
    }
}
