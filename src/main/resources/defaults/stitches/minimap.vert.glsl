// The minimap under shader packs (Stitch mod): include/vertex_body.glsl ported to the stitch interface.
// The plugin puts config.glsl's defines above this when it writes the resourcepack.

#define PI 3.14159
#define FL_ROTATE 1
#define FL_INV_ROT 2
#define FL_KEEP_CENTER 4
#define FL_NO_CLIP 8

// Screen layers around MAP_LAYER:
//   back frames (0..127): -128..-1, map: 0, markers (0..127): 1..128.85,
//   front frames (128..255): 130..257, markers (128..255): 259..386.85
#define MAP_LAYER 20.0
#define LAYER_STEP 0.05

const vec2 corners[] = vec2[](vec2(0, 0), vec2(0, 1), vec2(1, 1), vec2(1, 0));

int id(vec4 color) {
    color = round(color * 255);
    return int(color.r * 0x10000 + color.g * 0x100 + color.b);
}

int id(ivec2 uv) {
    return id(stitch_texel_fetch(uv));
}

mat2 mat2_rotate_z(float radians) {
    return mat2(
        cos(radians), -sin(radians),
        sin(radians), cos(radians)
    );
}

void place(inout StitchVertex v, vec2 map, bool isRight, float layer) {
    map *= vec2(2, -2) / stitch_screen_size;
#ifdef STITCH_HAS_SCREEN_POSITION
    stitch_set_screen_position(map + vec2(isRight ? 1 : -1, 1), layer);
#else
    v.hidden = true; // the shadow pass has no screen
#endif
    v.color = vec4(1);
    v.light = ivec2(240);
}

void stitch_vertex(inout StitchVertex v) {
    custom = 0;
    uvCoord = vec2(0);
    markerUv = vec2(0);
    b_meta = vec3(0);
    box = vec4(0);

    // The plugin's text displays have a clear background (0x000000FF). Vanilla's text background shader
    // discards it, but a shader pack's shadow pass draws it and the minimap casts a long shadow.
    if (all(equal(ivec4(round(v.color * 255.0)), ivec4(0, 0, 255, 0)))) {
        v.hidden = true;
        return;
    }

    vec2 texSize = vec2(stitch_texture_size());
    ivec2 uv = ivec2(v.uv * texSize);
    vec4 tint = v.color;

    int idx = -1;
    if (texSize != vec2(256)) {
        if (uv == ivec2(0, 128)) idx = 0;
        if (uv == ivec2(128, 128)) idx = 1;
        if (uv == ivec2(128, 0)) idx = 2;
        if (uv == ivec2(0, 0)) idx = 3;
    }
#ifdef STITCH_HAS_VERTEX_CORNER
    if (idx < 0 && v.corner >= 0) idx = v.corner;
#endif
    if (idx < 0) idx = 0;

    vec2 corner = corners[idx % 4];
    vec2 corner2 = corners[(idx + 1) % 4];
    ivec2 mapUV = uv - ivec2(corner2 * 128);

    vec4 testColor = stitch_texel_fetch(uv);
    int idTex = id(uv);

    float yaw = 0.0;
#ifdef STITCH_HAS_VIEW_ROTATION
    vec3 local = transpose(stitch_view_rotation()) * vec3(1, 0, 0);
    yaw = atan(local.z, local.x);
#endif
    mat2 rotAngle = mat2(1, 0, 0, 1);
    float autoScale = max(1.0, floor(min(stitch_screen_size.x / 320.0, stitch_screen_size.y / 240.0) * 0.5));

    if (id(mapUV + ivec2(0)) == 0xFF0000 && id(mapUV + ivec2(1, 0)) == 0x597D27 && id(mapUV + ivec2(2, 0)) == 0x3737DC) //Map
    {
        int meta = id(mapUV + ivec2(3, 0));
        bool isRight = meta == 0x3F6EDC || meta == 0x006A00;
        bool isRound = meta == 0x006A00 || meta == 0x5E2872;
        if (isRound)
            rotAngle = mat2_rotate_z(yaw);

        float rot_offset = (MAP_CROP_RADIUS + 1) / 128.0;
        vec4 rgbHeader = stitch_texel_fetch(mapUV + ivec2(4, 0));

        vec2 map;
        if (rgbHeader.a >= 0.5) // 24-bit RGB map (1 map <= 63px or 4 quadrant maps 64..126px)
        {
            ivec3 hc = ivec3(round(rgbHeader.rgb * 255.0));
            int rgbMeta = (hc.r * 3 + hc.g + hc.b) & 63;

            float contentSize = float(MAP_CONTENT_SIZE);
            vec2 qOffset = vec2(0.0);
            vec2 qSize = vec2(contentSize);
            if (rgbMeta >= 1 && rgbMeta <= 4)
            {
                float split = ceil(contentSize * 0.5);
                int qx = (rgbMeta - 1) & 1;
                int qy = (rgbMeta - 1) >> 1;
                qOffset = vec2(float(qx) * split, float(qy) * split);
                qSize = vec2(qx == 0 ? split : contentSize - split, qy == 0 ? split : contentSize - split);
            }

            vec2 globalPos = vec2(1.0) + qOffset + corner2 * qSize;
            map = rotAngle * (globalPos / 128.0 - rot_offset) + rot_offset;
            custom = isRound ? 7 : 6;
            uvCoord = globalPos;
            box = vec4(vec2(mapUV), qOffset);
            b_meta = vec3(qSize - vec2(1.0), 0.0);
        }
        else
        {
            map = rotAngle * (corner2 - rot_offset) + rot_offset;
            custom = isRound ? 2 : 1;
            uvCoord = corner2 * 128;
            box = vec4(mapUV, 0, 0); // where the map is in its texture, for stitch_final
        }

        vec4 scaleHeader = stitch_texel_fetch(mapUV + ivec2(5, 0));
        int uiScale = 0;
        if (scaleHeader.a >= 0.5)
        {
            ivec3 sc = ivec3(round(scaleHeader.rgb * 255.0));
            uiScale = (sc.r * 3 + sc.g + sc.b) & 63;
        }
        vec2 mapSize = vec2(128.0 * ((uiScale > 0 && uiScale <= 16) ? float(uiScale) : autoScale));

        map *= mapSize;

        if (isRight)
            map = map + MAP_OFFSET * vec2(-1, 1) - vec2(mapSize.x - (63 - MAP_CROP_RADIUS) / 64.0 * mapSize.x, 0);
        else
            map = map + MAP_OFFSET;

        place(v, map, isRight, MAP_LAYER);
    }
    else if (texSize == vec2(256) && round(testColor.a * 255) == 3 && ((idTex & 0xff00) == 0x0100)) //Markers
    {
        idx = int(round(testColor.r * 255)) - 1;
        corner = corners[idx % 4];
        vec4 metaScale = round(stitch_texel_fetch(uv + ivec2(0, 1 - corner.y * 2)) * 255);
        vec2 scaleData = metaScale.xy;
        int flags = int(metaScale.z);

        int meta = int(testColor.r*255-1) / 4;
        bool isRight = meta % 2 == 0;
        bool isRound = (meta / 2) % 2 != 0;

        vec2 pos = tint.rg;
        float angle = -tint.b * 2 * PI;

        if (isRound)
        {
            rotAngle = mat2_rotate_z(yaw);

            if ((flags & FL_ROTATE) == 0)
                angle -= yaw;
        }

        float offset = isRound ? (1.0 + MAP_CROP_RADIUS) / 128.0 : 0.5;

        int uiScale = 255 - int(round(tint.a * 255.0));
        vec2 mapSize = vec2(128.0 * ((uiScale > 0 && uiScale <= 16) ? float(uiScale) : autoScale));

        vec2 map = rotAngle * (mat2_rotate_z(angle) * ((corner - 0.5) / 64 * scaleData) + pos - 0.5) + offset;
        bool clip = (flags & FL_NO_CLIP) == 0;
        custom = clip ? (isRound ? 9 : 8) : 5;
        uvCoord = map * 128.0;
        markerUv = v.uv * texSize; // the glyph's texel, for stitch_final
        map *= mapSize;

        if (isRight)
            map = map + MAP_OFFSET * vec2(-1, 1) - vec2(mapSize.x - (63 - MAP_CROP_RADIUS) / 64.0 * mapSize.x, 0);
        else
            map = map + MAP_OFFSET;

        int zIndex = idTex & 0xff;
        ivec3 c = ivec3(round(tint.rgb * 255.0));
        float tie = float((c.x + c.y * 11 + c.z * 5) & 127) * (0.85 / 128.0);
        float markerLayer = (zIndex < 128 ? float(zIndex + 1) : float(zIndex + 131)) + tie;

        place(v, map, isRight, MAP_LAYER + markerLayer * LAYER_STEP);
    }
    else if (texSize == vec2(256) && round(testColor.a * 255) == 3 && ((idTex & 0xffff) == 0x0200)) //Square border
    {
        idx = int(round(testColor.r * 255)) - 1;
        corner = corners[idx % 4];
        custom = 4;

        int meta = int(testColor.r*255-1) / 4;
        bool isRight = meta % 2 == 0;
        vec3 scaleData = round(stitch_texel_fetch(uv + ivec2(0, 1 - corner.y * 2)).rgb * 255);
        int flags = int(scaleData.b);

        ivec2 stp = ivec2(round(v.uv * 256) - scaleData.xy * corner);

        //R = offset.x + 127
        //G = offset,y + 127
        //B = target map content size
        vec4 meta1 = round(stitch_texel_fetch(stp + ivec2(0, 2)) * 255);

        float angle = -tint.b * 2 * PI;
        if ((flags & FL_ROTATE) != 0)
            angle += (flags & FL_INV_ROT) != 0 ? -yaw : yaw;

        vec2 size = scaleData.xy - vec2(2, 0);

        box = vec4(stp + vec2(1, 0), size);
        b_meta = vec3(meta1.b, ((flags & FL_KEEP_CENTER) != 0) ? 1.0 : 0.0, 0);
        uvCoord = corner;

        int uiScale = 255 - int(round(tint.a * 255.0));
        vec2 mapSize = vec2(128.0 * ((uiScale > 0 && uiScale <= 16) ? float(uiScale) : autoScale));

        vec2 map = (mat2_rotate_z(angle) * (corner - 0.5) * (size / 128.0) + 0.5 + (meta1.rg - 127)/128.0) * mapSize;

        if (isRight)
            map = map + MAP_OFFSET * vec2(-1, 1) - vec2(mapSize.x, 0) + vec2((126 - MAP_CONTENT_SIZE) / 256.0) * vec2(1,-1) * mapSize;
        else
            map = map + MAP_OFFSET + vec2(-(126 - MAP_CONTENT_SIZE) / 256.0) * mapSize;

        int frameZ = int(round(tint.r * 255.0));
        float frameLayer = frameZ < 128 ? float(frameZ - 128) : float(frameZ + 2);

        place(v, map, isRight, MAP_LAYER + frameLayer * LAYER_STEP);
    }
    else if (texSize == vec2(256) && round(testColor.a * 255) == 3 && ((idTex & 0xffff) == 0x0300)) //Round border
    {
        idx = int(round(testColor.r * 255)) - 1;
        corner = corners[idx % 4];
        custom = 3;

        int meta = int(testColor.r*255-1) / 4;
        bool isRight = meta % 2 == 0;
        vec2 scaleData = round(stitch_texel_fetch(uv + ivec2(1 - corner.x * 2, 0)).rg * 255) + 1;

        ivec2 stp = ivec2(round(v.uv * 256) - scaleData * corner);

        //R  = flags
        //GB = total length
        vec4 meta1 = round(stitch_texel_fetch(stp + ivec2(2, 0)) * 255);

        //G = inner offset
        vec4 meta2 = round(stitch_texel_fetch(stp + ivec2(3, 0)) * 255);
        float lenData = meta1.g * 0x100 + meta1.b;
        vec2 widthData = meta2.gb;
        int flags = int(meta1.r);

        int partCount = int(ceil(lenData / 256));
        float width = ((scaleData.y - 2) / partCount) - meta2.g;

        b_meta = vec3(lenData, widthData);

        uvCoord = (corner - 0.5) * (1 + width / 4.0) * (128.0 / MAP_CONTENT_SIZE);

        float angle = tint.b * 2 * PI;

        if ((flags & FL_ROTATE) != 0)
            angle -= (flags & FL_INV_ROT) != 0 ? -yaw : yaw;

        uvCoord = mat2_rotate_z(angle) * uvCoord;

        box = vec4(stp + vec2(0, 1), scaleData - vec2(0, 2));

        int uiScale = 255 - int(round(tint.a * 255.0));
        vec2 mapSize = vec2(128.0 * ((uiScale > 0 && uiScale <= 16) ? float(uiScale) : autoScale));

        vec2 map = (corner * (1 + width / 4.0) - width / 8.0) * mapSize;

        if (isRight)
            map = map + MAP_OFFSET * vec2(-1, 1) - vec2(mapSize.x, 0) + vec2((126 - MAP_CONTENT_SIZE) / 256.0) * vec2(1,-1) * mapSize;
        else
            map = map + MAP_OFFSET + vec2(-(126 - MAP_CONTENT_SIZE) / 256.0) * mapSize;

        int frameZ = int(round(tint.r * 255.0));
        float frameLayer = frameZ < 128 ? float(frameZ - 128) : float(frameZ + 2);

        place(v, map, isRight, MAP_LAYER + frameLayer * LAYER_STEP);
    }
}
