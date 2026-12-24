

<div align="center">

# NMinimap

Serverside minimap based on core shaders

![](images/example_5.png)

</div>

### Features

- Round and square minimap
- Unlimited amount of custom markers
- Side of the screen selection (left or right)
- Scale of map from 0.5x (2x2 pixels = 1 block) to 8x (1 pixel = 8x8 blocks)
- Map frames that can be switched in-game
- Async work as much as possible
- Map size up to 126 x 126 pixels
- Automatic resource pack build
- Supported minecraft versions from 1.21.11 to 26.4
- Configurable mob and player radar

### Supported server platforms
- [Papermc](https://papermc.io/software/paper/)
- [Folia](https://papermc.io/software/folia/)
- [Spigot](https://www.spigotmc.org/) with a [lot of limitations](#running-on-spigot)

### Showcase

![](images/example_1.gif)
![](images/example_2.gif)
![](images/example_3.gif)


### Dependencies

- [AnvilORM](https://github.com/NezuShin/AnvilORM/releases/) 1.0.2 or newer
- [Packet events](https://www.spigotmc.org/resources/packetevents-api.80279/)
- [PassengerAPI](https://www.spigotmc.org/resources/passengerapi-entity-passenger-bug-fixes-more.117017/) (Optional; Needed for compatibility with another plugins)
- [PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.6245/) (Optional; If you need placeholders)

### Installation

- Install all [dependencies](#dependencies)
- Download jar from releases and put it to the server's plugins directory.
- Restart the server
- Install resource pack from `NMinimap/built-pack.zip`

Also, you can configure [PackMerger](https://www.spigotmc.org/resources/packmerger.132700/)
or [Resource Pack Manager](https://www.spigotmc.org/resources/resource-pack-manager.118574/) for automatic resource pack merge and distribution

### Permissions

- `nminimap.admin` - access for `/minimap admin` command
- `nminimap.command.minimap` - access for player `/minimap` commands (if enabled in config)
- `nminimap.scale.0_5/1/2/4/8` - access for `/minimap scale` command (if enabled in config)
- `nminimap.frame.<frame-name>` - access for `/minimap frame <frame-name>` when that frame has `require-permission` enabled
- `nminimap.allow-radar` - access for `/minimap radar enable` command (if enabled in config)
- `nminimap.bedrock-bypass` - allow Bedrock players to use the minimap despite Bedrock restrictions
- Another minimap commands can be accessed without any permissions (unless `general.commands.require-permission` is enabled)

### Admin commands
- `/minimap admin reload` - reload config
- `/minimap admin stats` - get statistics info
- `/minimap admin clean-cahced` - clean cached tiles of map

### User commands

- `/minimap scale 0.5/1/2/4/8` - set map scale. 0.5 - 2x2 pixels per block, 1 - one block per pixel, 2 - four blocks per pixel (2x2 zone), etc
- `/minimap uiscale auto/1/2/4/6/8` - set minimap UI pixel scale on screen (`auto` adapts to screen resolution; allowed values are configured under `display.ui-scale.allowed`)
- `/minimap side left/right` - set side of the screen where map will be displayed
- `/minimap style round/square` - set map round or square
- `/minimap disable/enable` - disable or enable map
- `/minimap radar disable/enable` - disable or enable mob radar
- `/minimap frame <name>/none` - set or remove minimap frame

### PlaceholderAPI Placeholders

#### Player related:
- `nminimap_enabled` - true or false
- `nminimap_is_bedrock` - true or false
- `nminimap_radar` - true or false
- `nminimap_scale` - 0.5, 1, 2, 4, 8
- `nminimap_uiscale` - current UI scale (`auto`, 1, 2, 4, 6, 8, ...)
- `nminimap_side` - right or left
- `nminimap_style` - round or square
- `nminimap_frame` - current map frame name; none if not set.

#### Statistics related:
- `nminimap_stats_loaded_tiles` - count of tiles in ram, number
- `nminimap_stats_cache_size` - total count of all cached chunks, number
- `nminimap_stats_enabled_maps` - how many players use map right now, number
- `nminimap_stats_bedrock_players` - how many Bedrock players are online, number
- `nminimap_stats_threads` - how many plugin's threads running right now, number
- `nminimap_stats_loading_chunks` - how many chunks are being rendered right now, number
- `nminimap_stats_render_queue` - how many chunks are waiting to be rendered, number
- `nminimap_stats_disk_total_space_g` - total available disk space in gigabytes, number (double)
- `nminimap_stats_disk_free_space_g` - free space on disk in gigabytes, number (double)
- `nminimap_stats_disk_total_space` - total available disk space in bytes, number
- `nminimap_stats_disk_free_space` - free space on disk in bytes, number
- `nminimap_stats_memory_used` - JVM heap memory used in bytes, number
- `nminimap_stats_memory_used_g` - JVM heap memory used in gigabytes, number (double)
- `nminimap_stats_memory_available` - JVM heap memory available until max (`-Xmx`) in bytes, number
- `nminimap_stats_memory_available_g` - JVM heap memory available until max (`-Xmx`) in gigabytes, number (double)
- `nminimap_stats_memory_nminimap` - estimated NMinimap tile memory usage in bytes, number
- `nminimap_stats_memory_nminimap_g` - estimated NMinimap tile memory usage in gigabytes, number (double)

### Markers

Markers are just font images with special marks on texture, so they have same limitations:
- No animations. But you can replace the icon to another one every AsyncMarkerRenderEvent call using API.
- Texture size is limited to 256 x 254 pixels (two extra columns used for marks)
- Note that large amount of big images can significantly slow down resource pack loading. 


To add marker, drop your image to `markers` directory and type `/minimap admin reload`. New resourcepack will be generated. \
You can make images smaller/bigger using the `icons` section in `markers.yml`. Like in `player_small` default marker. \
`keep-upright` (default `false`) keeps the icon screen-upright on a round map when `true`, or spins it with the map when `false`. This is baked into the resourcepack.

### Frames

Frames are borders drawn around the minimap. Players choose one with `/minimap frame <name>` (tab-complete lists available frames) or turn it off with `/minimap frame none`. New players get `player-defaults.frame`. If a frame has `require-permission: true`, players need `nminimap.frame.<frame-name>`.

To add a frame, drop PNG files into the `frames` directory, reference them in `frames.yml`, and type `/minimap admin reload`. New resourcepack will be generated.

Each frame has two layer lists: `square` (used when the map is square) and `round` (used when the map is round). You can combine as many layers as you want. Layer `type` does not have to match map style — a round map may use a square overlay, and a square map may use a round ring.

```yaml
frames:
  default:
    require-permission: false
    square:
      - texture: default_square
        type: square
        # z-index: 128   # omit to auto-assign 128, 129, ...
        offset:
          x: 0
          y: 0
    round:
      - texture: default_round
        type: round
        inset: 0
```

`texture` is the file name in `NMinimap/frames/` without `.png`. Omitted `z-index` values are 128, 129, …; use under 128 to draw behind the map.

Layer types:
- `type: square` — flat texture above or below the map. Max size is 254×256, min height is 5. `offset.x` / `offset.y` shift it on screen (−127 to 127). Set `preserve-center: true` to crop from the quarter points instead of the center when downsizing to `display.pixel-size` (keeps centered edge details like N/S/E/W compass letters intact).
- `type: round` — horizontal strip the shader wraps into a ring. Strips are sliced into 256px-wide rows; packed height must stay ≤ 256 (min width is 4). A 1px-tall strip can be very long; a thicker strip must be shorter. `inset` pulls the ring inward over the map.

Both types also support `rotate-with-player`. `inverse-rotation` flips the yaw-follow direction and only applies when `rotate-with-player` is true. You can add or replace layers at render time using [`AsyncFrameRenderEvent`](#frames-1).

Both types can automatically downscale to fit `display.pixel-size`. Draw frames for size 126:

![Same frame at two map-pixel-size values](images/frame_resize_example.png)

Layer type is independent of map style. This round map uses a round ring and a square title bar:

![Round ring and square title on a round map](images/frame_types_combine_example.png)

### Compatibility 

#### Core shaders and another plugins
Plugin uses `rendertype_text` shader, so shaders for hud or text decorations may not be compatible. In most plugins you must 
disable text decorations for NMinimap work.\
Patched shader examples for BetterHUD is already [provided](betterhud-patching.md). You can easily add compatibility using AI (or by hands if you are developer) via examples.

#### Minimap Mods

Plugin can turn off some mod-driven minimaps at all or while serverside minimap enabled:

![](images/example_4.gif)


Supported mods:
- [Xaero's Minimap](https://modrinth.com/mod/xaeros-minimap)
- [VoxelMap-Updated](https://modrinth.com/mod/voxelmap-updated)
- [JourneyMap](https://modrinth.com/mod/journeymap)
- Another mods do not have such functionality, or it is not documented. 

#### Iris/OptiFine shaders

They are not compatible by default. Compatibility can be added by installing [Stitch](https://github.com/AshleyThew/stitch) mod (0.6.4 or newer) mod on client side.  The resource pack already includes what Stitch needs (requires `resourcepack.copy-defaults.shaders: true` and `resourcepack.enable-stitch: true`).  
For players without it, you can disable NMinimap for Iris users with [NMinimapIrisBlocker](https://github.com/NezuShin/NMinimapIrisBlocker).  
Also, immediatelyfast mod support can't be supported by shader since 26.3.

![](images/iris_blocker_showcase.png)

#### Bedrock 

Bedrock is not supported yet due absolutely different render pipeline. Plugin will not allow bedrock players to turn on the minimap if [Geyser](https://modrinth.com/plugin/geyser) installed on server.\
Players with `nminimap.bedrock-bypass` can still use the commands.\
If you are Bedrock developer and want to contribute please [contact me](#help-and-support).

![](images/bedrock_example.png)

### How does it work?

#### Maps
Plugin spawns packet-based invisible item frames with a map in it and renders the map with special sequence on first row. 
Shader detects this row and places the map at corner of the screen. Vanilla maps still works (Except one map id used for display. Id is configurable).  
The first map column is also disabled for symmetry.

#### Markers

Marker images have for pixels with specific color on then's corners. For every combination of map style and screen corner image is being created. Four images in total \
Also color of image is used. Red is X position on map. Green is Y position on map. Blue is marker rotation.

#### Frames

Frames are font glyphs too. The plugin stamps metadata pixels onto each image (corners, size, offset, inset, rotate and inverse-rotate flags) and sends them as characters in the same text as markers. The shader recognizes those pixels and places the glyph on the minimap instead of drawing it as text. Square layers are positioned around the map; round layers are remapped from the strip into a ring in the fragment shader. The character color's red channel is z-index, so a layer can sit under the map (0–127) or over it (128–255) without editing the map pixels, and the blue channel rotates the layer on screen.

### API

Change player's map settings
```java
public void changeSettings(Player p) {
    var player = NMinimap.getInstance().getPlayersWithMap().stream().filter(i -> i.getPlayer().equals(p)).findFirst().orElse(null);

    player.setEnabled(true);
    player.setScale(MapScale.FARTHEST); // or 8 / 0.5
    player.getRight(true);
    player.setRound(true);
}
```

Draw on map and add markers. Both events being called on every map redraw. 

```java
@EventHandler
public void drawDot(AsyncMapRenderEvent event){
    MapCanvas canvas = event.getCanvas();

    // Draw a red pixel in the center of the map
    canvas.setRgb(canvas.getCenterX(), canvas.getCenterY(), 255, 0, 0);

    // Draw at a world coordinate (0, 0)
    int x = event.worldToCanvasX(0);
    int y = event.worldToCanvasY(0);
    canvas.setColor(x, y, Color.fromRGB(0, 255, 128));

    // Or use standard Java Graphics2D (lazily backed by the same pixel array, auto-disposed)
    Graphics2D g = canvas.getGraphics();
    g.setColor(new java.awt.Color(0, 128, 255, 128));
    g.fillOval(4, 4, 16, 16);
}

@EventHandler
public void drawMarker(AsyncMarkerRenderEvent e){
    List<NMapMarker> markers = e.getMarkers();

    String markerIcon = "player";//Icon from NMinimap/markers directory

    //Add marker with fixed location
    markers.add(new LocationMarker(markerIcon, new Location(e.getPlayer().getPlayer().getWorld(), 1, 1, 1)));

    int positionMarkerX = 0;//Accepts values from -127 to 127. -127 - left. 127 - right
    int positionMarkerY = 0;//-127 - top. 127 - bottom
    int positionMarkerRotation = 0;//from 0 to 256. 0 points top, 128 points bottom

    //Add marker with relative position on map.
    markers.add(new PositionMarker(markerIcon, positionMarkerX, positionMarkerY, positionMarkerRotation));

}
```

#### Frame-related api

Layer images are packed into the resourcepack on plugin load, so texture, type, offset, inset, `rotate-with-player` and `inverse-rotation` cannot change at render time. Z-index and rotation can.

Layers come from `FrameManager`, never from a constructor. `getLayers(texture)` returns every packed variant of one image in `NMinimap/frames/` — an image used by several frames with different offsets has one entry per variant.

Layers owned by the manager are shared between all players, so call `copy()` before changing one. The list in `AsyncFrameRenderEvent` is already a copy of the player's frame and is yours to modify.

```java
@EventHandler
public void drawFrame(AsyncFrameRenderEvent e) {
    List<FrameLayer> layers = e.getLayers();

    for (FrameLayer layer : layers)
        layer.setZIndex(200);//0-127 behind the map, 128-255 in front

    FrameManager frames = NMinimap.getInstance().getFrameManager();

    List<FrameLayer> variants = frames.getLayers("inventory_square");
    if (!variants.isEmpty()) {
        FrameLayer layer = variants.get(0).copy();
        layer.setRotation(64);//0-255 for a full turn, 0 points up
        layers.add(layer);
    }

    //Layers of another frame can be used too
    Frame frame = frames.getFrame("inventory");
    if (frame != null)
        for (FrameLayer layer : frame.layers(e.getPlayer().isRound()))
            layers.add(layer.copy());
}
```


### Inspirations
- [VanillaMinimaps](https://github.com/JNNGL/VanillaMinimaps)
- [Cartographer2](https://www.spigotmc.org/resources/cartographer-2-1-8-9-1-21-the-best-minimap-plugin-for-bukkit.46922/)
- [Minimap control](https://modrinth.com/plugin/minimap-control)


### Credits
- [NezuShin](https://github.com/NezuShin) - Plugin development
- [DartCat25](https://github.com/DartCat25) - Shader development
- [DEMEMZEA](https://github.com/DEMEMZEA) - Help with readme
- [Meisosi](https://github.com/meisosi) - Plugin development, `underground-layers` feature
- [RBLKtenarios](https://github.com/RBLKtenarios) - Greek translation
- [Ashley Thew](https://github.com/AshleyThew) - Iris/Optifine support via his [Stitch](https://github.com/AshleyThew/stitch) 


###  Looking for affordable and powerful Server hosting?
![](https://github.com/user-attachments/assets/48835c49-57bb-4067-a815-2b772651be29)
Make sure to check out [GaleniusNodes](https://billing.galeniusnodes.com/ref/nmap)! Starting at 3€/month.\
[With my link you can get 20% off Your first month](https://billing.galeniusnodes.com/ref/nmap)

### Help and support

If you have questions, want ask for a feature or report a bug - feel free to [open issue](https://github.com/NezuShin/NMinimap/issues),\
Also you can ask a question in the [discord server](https://discord.gg/rZ7gfCTr3Y).

### Running on spigot

Spigot is outdated server software and should not be used in production. However, it is possible to run NMinimap on Spigot.\
Main problem is that spigot, unlike paper, cannot load chunks asynchronously. To run on spigot, you need to set `performance.max-render-threads` config property to `1`. Otherwise, the server will freeze on chunck generation.\
Also recommended to set `display.scale.max` to 1 or 2 to reduce server load.
