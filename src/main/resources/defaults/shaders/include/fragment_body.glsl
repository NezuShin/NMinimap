#ifndef PI
#define PI 3.14159
#endif

if (
    ((custom == 1 || custom == 8) && (uvCoord.x < 1.0 || uvCoord.y < 1.0 || uvCoord.x > MAP_CONTENT_SIZE+1 || uvCoord.y > MAP_CONTENT_SIZE+1)) ||
    ((custom == 2 || custom == 7 || custom == 9) && length(uvCoord - 1 - MAP_CROP_RADIUS) > MAP_CROP_RADIUS)
)
    discard;
else if (custom == 6 || custom == 7) // 24-bit RGB map (2x2 texels per screen pixel)
{
    ivec2 lp = clamp(ivec2(floor(uvCoord - 1.0 - box.zw)), ivec2(0), ivec2(b_meta.xy));
    ivec2 base = ivec2(box.xy) + ivec2(lp.x * 2, (lp.y + 1) * 2);
    vec4 t00 = texelFetch(Sampler0, base, 0);
    if (t00.a < 0.5)
        discard;

    vec4 t10 = texelFetch(Sampler0, base + ivec2(1, 0), 0);
    vec4 t01 = texelFetch(Sampler0, base + ivec2(0, 1), 0);
    vec4 t11 = texelFetch(Sampler0, base + ivec2(1, 1), 0);

    ivec3 c00 = ivec3(round(t00.rgb * 255.0));
    ivec3 c10 = ivec3(round(t10.rgb * 255.0));
    ivec3 c01 = ivec3(round(t01.rgb * 255.0));
    ivec3 c11 = ivec3(round(t11.rgb * 255.0));

    int v0 = (c00.r * 3 + c00.g + c00.b) & 63;
    int v1 = (c10.r * 3 + c10.g + c10.b) & 63;
    int v2 = (c01.r * 3 + c01.g + c01.b) & 63;
    int v3 = (c11.r * 3 + c11.g + c11.b) & 63;

    int rgb24 = (v0 << 18) | (v1 << 12) | (v2 << 6) | v3;
    color = vec4(
        float((rgb24 >> 16) & 255) / 255.0,
        float((rgb24 >> 8) & 255) / 255.0,
        float(rgb24 & 255) / 255.0,
        1.0
    );
}
else if (custom == 3) //Round border
{
    int partCount = int(ceil(b_meta.x / 256));
    float width = ((box.w) / (partCount));
    vec2 normCoords = uvCoord;
    vec2 coords = vec2(atan(-normCoords.x, normCoords.y) / PI * 0.5 + 0.5, (64 + (width - b_meta.y) - length(normCoords) * 128) / width);

    if (coords.y < 0 || coords.y > 1)
        discard;

    float prt = clamp(coords.x * b_meta.x / 256, 0.0001, b_meta.x / 256 - 0.0001);
    float part = floor(prt);
    float inpart = prt - part;

    color = texelFetch(Sampler0, ivec2(box.xy
    + vec2(inpart, coords.y) * vec2(box.z, (width))
    + vec2(0, part * (width))
    ), 0);
}
else if (custom == 4) //Square border
{
    vec2 uv = box.xy;

    float crop = (b_meta.r - MAP_CONTENT_SIZE) / (2 + 7/128.0);

    if (b_meta.g > 0.5)
    {
        vec2 t = uvCoord * box.zw;
        vec2 lo = box.zw * 0.25 + crop * 0.5;
        vec2 hi = box.zw * 0.75 - crop * 0.5;

        uv.x += t.x + (t.x < lo.x ? -crop : (t.x >= hi.x ? crop : 0.0));
        uv.y += t.y + (t.y < lo.y ? -crop : (t.y >= hi.y ? crop : 0.0));
    }
    else
    {
        if (uvCoord.x < 0.5)
            uv.x += uvCoord.x * box.z - crop;
        else
            uv.x += (uvCoord.x - 0.5) * box.z + box.z * 0.5 + crop;

        if (uvCoord.y < 0.5)
            uv.y += uvCoord.y * box.w - crop;
        else
            uv.y += (uvCoord.y - 0.5) * box.w + box.w * 0.5 + crop;
    }

    if (uv != clamp(uv, box.xy, box.xy + box.zw))
        discard;

    color = texelFetch(Sampler0, ivec2(uv), 0);
}