package pt.molduratv;

import android.app.AlertDialog;
import android.content.*;
import java.text.DateFormat;
import java.util.*;

final class Diagnostics {
    private final SharedPreferences preferences;
    private static final Object HISTORY_LOCK = new Object();
    Diagnostics(Context context) {
        preferences = context.getApplicationContext().getSharedPreferences("diagnostics",0);
    }
    void record(String file,String category,String detail) {
        synchronized (HISTORY_LOCK) {
            FailureLog log = read();
            log.add(file,category,detail,System.currentTimeMillis()); save(log);
        }
    }
    /** Synchronous on purpose: the process ends right after this call. */
    @android.annotation.SuppressLint("ApplySharedPref")
    void crash(Throwable error) {
        synchronized (HISTORY_LOCK) {
            FailureLog log = read(); log.add("MolduraTV","Falha inesperada","A app fechou: "+FailureLog.crash(error),System.currentTimeMillis());
            try { preferences.edit().putString("history",log.encode()).commit(); } catch (org.json.JSONException ignored) { }
        }
    }
    /** Android 11+: terminations that never reach Java, limited to when the app was on screen. */
    void previousExits(Context context) {
        if (android.os.Build.VERSION.SDK_INT < 30) return;
        android.app.ActivityManager manager = context.getSystemService(android.app.ActivityManager.class);
        if (manager == null) return;
        long seen = preferences.getLong("exitsSeen",0), latest = seen;
        try {
            for (android.app.ApplicationExitInfo exit : manager.getHistoricalProcessExitReasons(null,0,5)) {
                if (exit.getTimestamp() <= seen) continue;
                latest = Math.max(latest,exit.getTimestamp());
                if (exit.getImportance() > android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) continue;
                int reason = exit.getReason();
                String detail = reason == android.app.ApplicationExitInfo.REASON_LOW_MEMORY ? "O Android fechou a app por falta de memória. Experimenta Qualidade das fotografias: Económico."
                    : reason == android.app.ApplicationExitInfo.REASON_ANR ? "O Android fechou a app por falta de resposta."
                    : reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE ? "Falha num componente do sistema ou descodificador." : null;
                if (detail != null) record("MolduraTV","Encerramento anterior",detail);
            }
        } catch (RuntimeException ignored) { return; }
        if (latest > seen) preferences.edit().putLong("exitsSeen",latest).apply();
    }
    void playback(String file,androidx.media3.common.PlaybackException error) {
        int code=error.errorCode;
        String category,detail;
        if(code>=2000 && code<3000) { category="Leitura e acesso"; detail="Não foi possível ler o ficheiro. Verifica a ligação e as permissões."; }
        else if(code>=3000 && code<4000) { category="Formato do ficheiro"; detail="O leitor não conseguiu interpretar este ficheiro."; }
        else if(code>=4000 && code<5000) { category="Descodificação"; detail="O descodificador disponível não conseguiu reproduzir este conteúdo."; }
        else if(code>=5000 && code<6000) { category="Saída de áudio"; detail="Não foi possível inicializar ou manter o som."; }
        else { category="Reprodução"; detail="O leitor interrompeu a reprodução deste ficheiro."; }
        record(file,category,detail+" ("+error.getErrorCodeName()+")");
    }
    private FailureLog read() { return FailureLog.decode(preferences.getString("history","[]")); }
    private void save(FailureLog log) {
        try { preferences.edit().putString("history",log.encode()).apply(); } catch (org.json.JSONException ignored) { }
    }
    void show(Context context,Runnable rebuild) {
        StringBuilder body = new StringBuilder();
        final FailureLog log;
        synchronized (HISTORY_LOCK) { log = read(); }
        for (FailureLog.Entry entry : log.entries()) body.append(DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(entry.time)))
            .append(" · ").append(entry.category).append("\n").append(entry.file).append("\n")
            .append(entry.detail).append(entry.count > 1 ? " ("+entry.count+" vezes)" : "").append("\n\n");
        new AlertDialog.Builder(context).setTitle("Diagnóstico · últimas ocorrências")
            .setMessage(body.length() == 0 ? "Ainda não há ocorrências registadas." : body.toString())
            .setPositiveButton("Fechar",null).setNeutralButton("Limpar histórico",(d,w) -> {
                synchronized (HISTORY_LOCK) { save(new FailureLog()); }
            })
            .setNegativeButton("Reconstruir índice",(d,w) -> rebuild.run()).show();
    }
}
