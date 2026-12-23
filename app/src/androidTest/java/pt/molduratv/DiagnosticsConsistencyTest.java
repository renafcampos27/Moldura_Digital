package pt.molduratv;

import android.content.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import org.junit.runner.RunWith;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class DiagnosticsConsistencyTest {
    private Context context;
    private SharedPreferences preferences;
    private String previous;
    @Before public void setup() {
        context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences=context.getSharedPreferences("diagnostics",0); previous=preferences.getString("history",null);
        preferences.edit().remove("history").commit();
    }
    @After public void restore() {
        SharedPreferences.Editor edit=preferences.edit();
        if(previous==null) edit.remove("history"); else edit.putString("history",previous);
        edit.commit();
    }
    @Test public void activityAndDreamInstancesDoNotOverwriteEachOther() {
        Diagnostics activity=new Diagnostics(context),dream=new Diagnostics(context);
        activity.record("a.jpg","Leitura","a"); dream.record("b.jpg","Leitura","b"); activity.record("c.jpg","Leitura","c");
        FailureLog saved=FailureLog.decode(preferences.getString("history","[]"));
        assertEquals(3,saved.entries().size()); assertEquals("b.jpg",saved.entries().get(1).file);
    }
    @Test public void concurrentInstancesPreserveRepeatedFailureCounts() throws Exception {
        Diagnostics a=new Diagnostics(context),b=new Diagnostics(context);
        ExecutorService workers=Executors.newFixedThreadPool(2);
        try {
            Future<?> first=workers.submit(()-> { for(int i=0;i<25;i++) a.record("same.jpg","Leitura","Falha"); });
            Future<?> second=workers.submit(()-> { for(int i=0;i<25;i++) b.record("same.jpg","Leitura","Falha"); });
            first.get(10,TimeUnit.SECONDS); second.get(10,TimeUnit.SECONDS);
            assertEquals(50,FailureLog.decode(preferences.getString("history","[]")).entries().get(0).count);
        } finally { workers.shutdownNow(); }
    }
}
