package pt.molduratv;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.view.Display;
import java.util.*;

/** Advertised capabilities are not a playback or concurrency guarantee. */
final class VideoSupport {
    static String describe(Context context) {
        StringBuilder text=new StringBuilder("A reprodução de 4K, HDR e Dolby Vision está disponível automaticamente quando o Android e o equipamento suportam o ficheiro. Não é bloqueada por o ecrã ser SDR.\n\n");
        DisplayManager manager=(DisplayManager)context.getSystemService(Context.DISPLAY_SERVICE);
        Display display=manager==null?null:manager.getDisplay(Display.DEFAULT_DISPLAY);
        List<String> hdr=new ArrayList<>();
        if(display!=null) {
            for(int type:supportedHdrTypes(display)) {
                if(type==Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION) hdr.add("Dolby Vision");
                else if(type==Display.HdrCapabilities.HDR_TYPE_HDR10) hdr.add("HDR10");
                else if(type==Display.HdrCapabilities.HDR_TYPE_HLG) hdr.add("HLG");
                else if(type==Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS) hdr.add("HDR10+");
            }
            Display.Mode mode=display.getMode();
            text.append("Saída atual: ").append(mode.getPhysicalWidth()).append('×').append(mode.getPhysicalHeight()).append("\n");
        }
        text.append("HDR anunciado pelo ecrã: ").append(hdr.isEmpty()?"nenhum / SDR":String.join(", ",hdr)).append("\n");
        boolean hevc=false,dolby=false;
        try {
            for(MediaCodecInfo codec:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if(codec.isEncoder()) continue;
                for(String mime:codec.getSupportedTypes()) { hevc|=mime.equalsIgnoreCase("video/hevc"); dolby|=mime.equalsIgnoreCase("video/dolby-vision"); }
            }
            text.append("Descodificador HEVC anunciado: ").append(hevc?"sim":"não");
            text.append("\nDescodificador Dolby Vision anunciado: ").append(dolby?"sim":"não");
        } catch(RuntimeException unavailable) { text.append("Informação dos descodificadores indisponível."); }
        return text.append("\n\nEstes dados não garantem todos os perfis, 4K/60 fps ou dois vídeos pesados em simultâneo. Num par, cada lado pode ter formato diferente; a composição HDR + SDR depende do Android e da box. Num ecrã SDR não existe saída HDR real; a conversão de cor ou camada compatível depende do sistema e do ficheiro. A app não força Dolby Vision nem converte os originais.").toString();
    }
    @SuppressWarnings("deprecation") // Required on Android 8–13; mode-specific API starts at 34.
    private static int[] supportedHdrTypes(Display display) {
        return android.os.Build.VERSION.SDK_INT>=34?display.getMode().getSupportedHdrTypes():display.getHdrCapabilities().getSupportedHdrTypes();
    }
}
