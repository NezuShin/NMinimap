package su.nezushin.nminimap.markers;

import org.jetbrains.annotations.ApiStatus;
import su.nezushin.nminimap.resourcepack.GlyphVariant;
import su.nezushin.nminimap.resourcepack.PackContext;
import su.nezushin.nminimap.util.ImageCanvasUtil;
import su.nezushin.nminimap.util.config.Config;

import javax.imageio.ImageIO;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Registry of marker icons packed into the resourcepack.
 */
public class MarkerManager {

    private Map<String, String[]> markerImages = new HashMap<>();

    /**
     * @param image marker image name in {@code NMinimap/markers/}, without extension
     * @return the character to print the marker with, or null when there is no such marker
     */
    public String getMarkerIcon(String image, boolean isRight, boolean isRoundMap) {
        var symbols = markerImages.get(image);
        return symbols == null ? null : symbols[(isRoundMap ? 2 : 0) + (isRight ? 0 : 1)];
    }

    public boolean hasMarker(String image) {
        return markerImages.containsKey(image);
    }

    public Set<String> getMarkerNames() {
        return markerImages.keySet();
    }

    @ApiStatus.Internal
    public void bake(PackContext context, File markersDir) {
        Map<String, String[]> markerImages = new HashMap<>();
        var files = markersDir.listFiles();
        if (files == null) {
            this.markerImages = markerImages;
            return;
        }

        for (var file : files) {
            var name = file.getName();
            var dot = name.lastIndexOf('.');
            if (!file.isFile() || dot < 1)
                continue;
            var markerName = name.substring(0, dot);

            try {
                var image = ImageIO.read(file);
                if (image == null) {
                    context.logger().severe("Marker image \"" + markerName + "\" could not be read!");
                    continue;
                }

                var variants = GlyphVariant.MARKER;
                var imageNames = new String[variants.length];
                var written = new ArrayList<File>(variants.length);
                var flags = ImageCanvasUtil.markerFlags(
                        Config.getMarkerKeepUpright(markerName),
                        Config.getMarkerClip(markerName));
                var size = Config.getMarkerSize(markerName);
                var zIndex = Config.getMarkerZIndex(markerName);
                try {
                    for (var i = 0; i < variants.length; i++) {
                        imageNames[i] = markerName + variants[i].suffix();
                        var outFile = context.imageFile(imageNames[i]);
                        ImageCanvasUtil.processPng(image, variants[i].colors(), outFile, size, 1, flags, zIndex);
                        written.add(outFile);
                    }
                } catch (Exception ex) {
                    written.forEach(File::delete);
                    throw ex;
                }

                var symbols = new String[variants.length];
                for (var i = 0; i < variants.length; i++)
                    symbols[i] = context.registerGlyph(imageNames[i]);
                markerImages.put(markerName, symbols);
            } catch (Exception ex) {
                context.logger().severe("Marker image \"" + markerName + "\" could not be packed: " + ex.getMessage());
            }
        }

        this.markerImages = markerImages;
    }
}
