package pt.molduratv;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import java.util.*;

public final class AppSettings {
    private final SharedPreferences prefs;
    public final List<String> roots = new ArrayList<>();
    public int seconds, order, layoutMode, motionMode, liveMode,qualityMode,screenInfo,photoLayout,stopHours;
    public PlaybackFilter filter = PlaybackFilter.all();
    public Selection selection = Selection.NONE;
    public boolean crop, muted, loop, smartPhotos, resume, music;
    public AppSettings(Context context) {
        prefs = context.getSharedPreferences("collection", Context.MODE_PRIVATE);
        seconds = prefs.getInt("seconds", 60); order = prefs.getInt("order", 0);
        if(order<0 || order>=CollectionOrder.LABELS.length) order=CollectionOrder.NAME;
        if(!SettingsBackup.DURATIONS.contains(seconds)) seconds=60;
        resume=prefs.getBoolean("resume",true); music=prefs.getBoolean("music",false);
        stopHours=prefs.getInt("stopHours",0); if(!SettingsBackup.STOP_HOURS.contains(stopHours)) stopHours=0;
        try { selection=Selection.read(new org.json.JSONObject(prefs.getString("selection","{}"))); }
        catch(org.json.JSONException | IllegalArgumentException ignored) { selection=Selection.NONE; }
        screenInfo=prefs.getInt("screenInfo",OverlayText.OFF);
        if(screenInfo<0 || screenInfo>3) screenInfo=OverlayText.OFF;
        qualityMode=prefs.getInt("qualityMode",ImageBudget.AUTOMATIC);
        if(qualityMode<0 || qualityMode>2) qualityMode=ImageBudget.AUTOMATIC;
        crop = prefs.getBoolean("crop", false); muted = prefs.getBoolean("muted", false);
        loop = prefs.getBoolean("loop", true);
        smartPhotos = prefs.getBoolean("smartPhotos", true);
        layoutMode = prefs.getInt("layoutMode", smartPhotos ? PhotoSlides.AUTOMATIC : PhotoSlides.INDIVIDUAL);
        if (layoutMode < 0 || layoutMode > 2) layoutMode = PhotoSlides.AUTOMATIC;
        smartPhotos = layoutMode != PhotoSlides.INDIVIDUAL;
        photoLayout = prefs.getInt("photoLayout", PhotoSlides.photoModeFor(layoutMode));
        if (photoLayout < 0 || photoLayout > PhotoSlides.PHOTO_ALWAYS_TWO) photoLayout = PhotoSlides.PHOTO_AUTOMATIC;
        motionMode = prefs.getInt("motionMode",MotionPhotos.PHOTO);
        liveMode=prefs.getInt("liveMode",LivePhotos.BOTH);
        if(liveMode<0 || liveMode>3) liveMode=LivePhotos.BOTH;
        if (motionMode < 0 || motionMode > 2) motionMode=MotionPhotos.PHOTO;
        try { filter=PlaybackFilter.read(new org.json.JSONObject(prefs.getString("playbackFilter", "{}"))); }
        catch (org.json.JSONException | IllegalArgumentException ignored) { filter=PlaybackFilter.all(); }
        if(prefs.getInt("filterRevision",0)<1) filter=filter.upgradeFormats();
        try {
            JSONArray values = new JSONArray(prefs.getString("roots", "[]"));
            for (int i = 0; i < values.length() && roots.size() < SettingsBackup.MAX_FOLDERS; i++) {
                String root = values.getString(i);
                // One damaged reference must not stop the app, a backup or the screensaver from opening.
                try { FolderSource.validate(root, true); if (!roots.contains(root)) roots.add(root); }
                catch (IllegalArgumentException damaged) { /* Skip only this folder. */ }
            }
        } catch (org.json.JSONException ignored) { /* Start with an empty collection. */ }
    }
    public void save() {
        final String rules, choice;
        selection = selection.keeping(roots);
        try { rules = filter.json().toString(); choice = selection.json().toString(); }
        catch (org.json.JSONException error) { throw new IllegalStateException(error); }
        smartPhotos = layoutMode != PhotoSlides.INDIVIDUAL;
        prefs.edit().putString("playbackFilter",rules).putInt("filterRevision",1).putString("selection",choice).putInt("stopHours",stopHours)
            .putBoolean("resume",resume).putBoolean("music",music).putInt("screenInfo",screenInfo).putInt("photoLayout",photoLayout).putString("roots", new JSONArray(roots).toString())
            .putInt("seconds", seconds).putInt("order", order).putBoolean("crop", crop)
            .putBoolean("muted", muted).putBoolean("loop", loop).putBoolean("smartPhotos", smartPhotos)
            .putInt("layoutMode", layoutMode).putInt("motionMode",motionMode).putInt("liveMode",liveMode).putInt("qualityMode",qualityMode).apply();
    }
    public SettingsBackup.Data snapshot() {
        return new SettingsBackup.Data(roots, seconds, order, crop, muted, loop, smartPhotos, layoutMode,motionMode,filter,liveMode,qualityMode,resume,screenInfo,photoLayout,music,stopHours,selection);
    }
    public void restore(SettingsBackup.Data data) {
        roots.clear(); roots.addAll(data.roots);
        seconds = data.seconds; order = data.order;
        crop = data.crop; muted = data.muted; loop = data.loop;
        smartPhotos = data.smartPhotos;
        layoutMode = data.layoutMode;
        motionMode = data.motionMode;
        filter = data.filter;
        liveMode=data.liveMode;
        qualityMode=data.qualityMode;
        resume=data.resume; screenInfo=data.screenInfo; photoLayout=data.photoLayout; music=data.music; stopHours=data.stopHours; selection=data.selection;
        save();
    }
}
