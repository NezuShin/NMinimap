// The minimap under shader packs (Stitch mod): include/fragment_body.glsl ported to the stitch interface.
// The plugin puts config.glsl's defines above this when it writes the resourcepack.
// custom: 1 square map, 2 round map, 3 round border, 4 square border, 5 marker, 0 not the minimap's

#define PI 3.14159

vec4 minimap(vec4 color) {
    if (
        (custom == 1 && (uvCoord.x < 1.0 || uvCoord.y < 1.0 || uvCoord.x > MAP_CONTENT_SIZE+1 || uvCoord.y > MAP_CONTENT_SIZE+1)) ||
        (custom == 2 && length(uvCoord - 1 - MAP_CROP_RADIUS) > MAP_CROP_RADIUS)
    )
        return vec4(0);
    else if (custom == 3) //Round border
    {
        int partCount = int(ceil(b_meta.x / 256));
        float width = ((box.w) / (partCount));
        vec2 normCoords = uvCoord;
        vec2 coords = vec2(atan(-normCoords.x, normCoords.y) / PI * 0.5 + 0.5, (64 + (width - b_meta.y) - length(normCoords) * 128) / width);

        if (coords.y < 0 || coords.y > 1)
            return vec4(0);

        float prt = clamp(coords.x * b_meta.x / 256, 0.0001, b_meta.x / 256 - 0.0001);
        float part = floor(prt);
        float inpart = prt - part;

        color = stitch_texel_fetch(ivec2(box.xy
        + vec2(inpart, coords.y) * vec2(box.z, (width))
        + vec2(0, part * (width))
        ));
    }
    else if (custom == 4) //Square border
    {
        vec2 uv = box.xy;

        float crop = (b_meta.r - MAP_CONTENT_SIZE) / (2 + 7/128.0);

        if (uvCoord.x < 0.5)
            uv.x += uvCoord.x * box.z - crop;
        else
            uv.x += (uvCoord.x - 0.5) * box.z + box.z * 0.5 + crop;

        if (uvCoord.y < 0.5)
            uv.y += uvCoord.y * box.w - crop;
        else
            uv.y += (uvCoord.y - 0.5) * box.w + box.w * 0.5 + crop;

        if (uv != clamp(uv, box.xy, box.xy + box.zw))
            return vec4(0);

        color = stitch_texel_fetch(ivec2(uv));
    }
    return color.a < 0.1 ? vec4(0) : color;
}

vec4 stitch_texel(StitchFragment f, vec4 texel) {
    return custom == 0 ? texel : minimap(texel);
}

// Drawn as the core shader draws it: no lighting, tint or fog
bool stitch_final(out vec4 color) {
    color = vec4(0);
    if (custom == 0)
        return false;
    vec4 texel = vec4(0);
    if (custom == 1 || custom == 2)
        texel = stitch_texel_fetch(ivec2(box.xy + min(floor(uvCoord), vec2(127))));
    else if (custom == 5)
        texel = stitch_texel_fetch(ivec2(floor(uvCoord)));
    color = minimap(texel);
    if (color.a == 0.0)
        discard;
    return true;
}
