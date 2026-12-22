package su.nezushin.nminimap.util;

import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.World;
import su.nezushin.nminimap.NMinimap;
import su.nezushin.nminimap.util.config.Config;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

public class ChunkLoadingUtil {


    private static boolean isPaper;


    public static boolean isPaper() {
        return isPaper;
    }

    static {
        try {
            Class.forName("com.destroystokyo.paper.utils.PaperPluginLogger");
            isPaper = true;
        } catch (Exception ex) {
            isPaper = false;
        }
    }


    /**
     * Loads a chunk and gives back a way to get its block snapshot. Call {@link Supplier#get()} on the render thread.
     * <p>
     * Paper allows reading chunk data from any thread, so the snapshot is taken when {@code get()} is called,
     * off the main thread. Spigot stops the server when chunk data is read off the main thread
     * ("Accessing PalettedContainer from multiple threads"), so there the snapshot is taken on the main
     * thread right after loading, and {@code get()} just returns it.
     */
    public static CompletableFuture<Supplier<ChunkSnapshot>> getChunkSnapshotAt(World w, int x, int z) {
        return getChunkSnapshotAt(w, x, z, true);
    }

    /**
     * Loads a chunk (optionally generating it on Paper when {@code generate} is true) and gives back
     * a way to get its block snapshot. Returns {@code null} from the future when {@code generate} is
     * false and the chunk does not exist on Paper.
     */
    public static CompletableFuture<Supplier<ChunkSnapshot>> getChunkSnapshotAt(World w, int x, int z, boolean generate) {

        if (isPaper) {
            return w.getChunkAtAsync(x, z, generate)
                    .thenApply(chunk -> chunk != null ? () -> takeSnapshot(chunk) : null);
        }

        CompletableFuture<Supplier<ChunkSnapshot>> future = new CompletableFuture<>();
        NMinimap.sync(() -> {
            try {
                var snapshot = takeSnapshot(w.getChunkAt(x, z));
                future.complete(() -> snapshot);
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });

        return future;
    }

    /**
     * Loads a neighbor chunk for biome sampling only, without generating new chunks.
     * On Paper uses {@code getChunkAtAsync(..., false)}; on Spigot only snapshots already-loaded chunks.
     */
    public static CompletableFuture<Supplier<ChunkSnapshot>> getBiomeSnapshotAt(World w, int x, int z) {
        if (isPaper) {
            return w.getChunkAtAsync(x, z, false)
                    .thenApply(chunk -> chunk != null ? () -> chunk.getChunkSnapshot(false, true, false) : null);
        }

        CompletableFuture<Supplier<ChunkSnapshot>> future = new CompletableFuture<>();
        NMinimap.sync(() -> {
            try {
                if (!w.isChunkLoaded(x, z)) {
                    future.complete(null);
                    return;
                }
                var snapshot = w.getChunkAt(x, z).getChunkSnapshot(false, true, false);
                future.complete(() -> snapshot);
            } catch (Throwable t) {
                future.complete(null);
            }
        });
        return future;
    }

    private static ChunkSnapshot takeSnapshot(Chunk chunk) {
        return chunk.getChunkSnapshot(true, Config.blockColorProvider.usesBiomes(), false);
    }
}
