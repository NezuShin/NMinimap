#define FL_ROTATE 1
#define FL_INV_ROT 2
#define FL_KEEP_CENTER 4
#define FL_NO_CLIP 8

// Depth layer spacing around MAP_DEPTH (works for both standard-Z < 0 and reverse-Z > 0):
//   back frames (0..127): -128..-1, map: 0, markers (0..127): 1..128.85,
//   front frames (128..255): 130..257, markers (128..255): 259..386.85
#define DEPTH_STEP 0.000024

vec2 texSize = textureSize(Sampler0, 0);
ivec2 uv = ivec2(UV0 * texSize);

const vec2 corners[] = vec2[](vec2(0, 0), vec2(0, 1), vec2(1, 1), vec2(1, 0));
#ifdef UNREL_ID //We can't rely on gl_VertexID as is cause of merged buffer
    #if defined(GL_ARB_shader_draw_parameters) && !defined(NO_PARAMS) //Take a shortcut if gpu can do it
int idx = gl_VertexID - gl_BaseVertexARB;
    #else //Take by uv
int idx = 0;
if (texSize != vec2(256))
{
    if (uv == ivec2(0, 128)) idx = 0;
    if (uv == ivec2(128, 128)) idx = 1;
    if (uv == ivec2(128, 0)) idx = 2;
    if (uv == ivec2(0, 0)) idx = 3;
}
    #endif
#else
int idx = gl_VertexID;
#endif

vec2 corner = corners[idx % 4];
vec2 corner2 = corners[(idx + 1) % 4];
ivec2 mapUV = uv - ivec2(corner2 * 128);

vec4 testColor = texelFetch(Sampler0, uv, 0);
int idTex = id(uv);

custom = 0;

vec3 local = transpose(mat3(ModelViewMat)) * vec3(1, 0, 0);
float yaw = atan(local.z, local.x);
mat2 rotAngle = mat2(1, 0, 0, 1);
#ifdef MAP_ABSOLUTE_SIZES
float autoScale = max(1.0, floor(min(ScreenSize.x / 320.0, ScreenSize.y / 240.0) * 0.5));
#endif

// if (texSize == vec2(128) && id(ivec2(0)) == 0xFF0000 && id(ivec2(1, 0)) == 0x597D27 && id(ivec2(2, 0)) == 0x3737DC) //Map
if (id(mapUV + ivec2(0)) == 0xFF0000 && id(mapUV + ivec2(1, 0)) == 0x597D27 && id(mapUV + ivec2(2, 0)) == 0x3737DC) //Map
{
    int meta = id(mapUV + ivec2(3, 0));
    bool isRight = meta == 0x3F6EDC || meta == 0x006A00;
    bool isRound = meta == 0x006A00 || meta == 0x5E2872;
    if (isRound)
        rotAngle = mat2_rotate_z(yaw);

    float rot_offset = (MAP_CROP_RADIUS + 1) / 128.0;
    vec4 rgbHeader = texelFetch(Sampler0, mapUV + ivec2(4, 0), 0);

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
    }

    vec4 scaleHeader = texelFetch(Sampler0, mapUV + ivec2(5, 0), 0);
    int uiScale = 0;
    if (scaleHeader.a >= 0.5)
    {
        ivec3 sc = ivec3(round(scaleHeader.rgb * 255.0));
        uiScale = (sc.r * 3 + sc.g + sc.b) & 63;
    }
    #ifdef MAP_ABSOLUTE_SIZES
    vec2 mapSize = vec2(128.0 * ((uiScale > 0 && uiScale <= 16) ? float(uiScale) : autoScale));
    #else
    vec2 mapSize = MAP_SIZE;
    #endif

    map *= mapSize;

    if (isRight)
        map = map + MAP_OFFSET * vec2(-1, 1) - vec2(mapSize.x - (63 - MAP_CROP_RADIUS) / 64.0 * mapSize.x, 0);
    else
        map = map + MAP_OFFSET;
    
    #ifdef MAP_ABSOLUTE_SIZES
    map *= vec2(2, -2) / ScreenSize;
    #else
    map *= vec2(1, -ProjMat[1][1]/ProjMat[0][0]);
    #endif

    gl_Position = vec4(map + vec2(isRight? 1 : -1, 1), MAP_DEPTH, 1);
    vertexColor = vec4(1);

    sphericalVertexDistance = 0;
    cylindricalVertexDistance = 0;
}
else if (texSize == vec2(256) && round(testColor.a * 255) == 3 && ((idTex & 0xff00) == 0x0100)) //Markers
{
#if !defined(GL_ARB_shader_draw_parameters) || defined(NO_PARAMS) //Checking color if GPU doesn't have extension
    idx = int(round(testColor.r * 255)) - 1;
    corner = corners[idx % 4];
#endif
    vec4 metaScale = round(texelFetch(Sampler0, uv + ivec2(0, 1 - corner.y * 2), 0) * 255);
    vec2 scaleData = metaScale.xy;
    int flags = int(metaScale.z);

    int meta = int(testColor.r*255-1) / 4;
    bool isRight = meta % 2 == 0;
    bool isRound = (meta / 2) % 2 != 0;

    vec2 pos = Color.rg;
    float angle = -Color.b * 2 * PI;

    if (isRound)
    {
        rotAngle = mat2_rotate_z(yaw);

        if ((flags & FL_ROTATE) == 0)
            angle -= yaw;
    }

    float offset = isRound ? (1.0 + MAP_CROP_RADIUS) / 128.0 : 0.5;

    int uiScale = 255 - int(round(Color.a * 255.0));
    #ifdef MAP_ABSOLUTE_SIZES
    vec2 mapSize = vec2(128.0 * ((uiScale > 0 && uiScale <= 16) ? float(uiScale) : autoScale));
    #else
    vec2 mapSize = MAP_SIZE;
    #endif

    vec2 map = rotAngle * (mat2_rotate_z(angle) * ((corner - 0.5) / 64 * scaleData) + pos - 0.5) + offset;
    if ((flags & FL_NO_CLIP) == 0)
    {
        custom = isRound ? 9 : 8;
        uvCoord = map * 128.0;
    }
    map *= mapSize;

    if (isRight)
        map = map + MAP_OFFSET * vec2(-1, 1) - vec2(mapSize.x - (63 - MAP_CROP_RADIUS) / 64.0 * mapSize.x, 0);
    else
        map = map + MAP_OFFSET;

    #ifdef MAP_ABSOLUTE_SIZES
    map *= vec2(2, -2) / ScreenSize;
    #else
    map *= vec2(1, -ProjMat[1][1]/ProjMat[0][0]);
    #endif

    int zIndex = idTex & 0xff;
    ivec3 c = ivec3(round(Color.rgb * 255.0));
    float tie = float((c.x + c.y * 11 + c.z * 5) & 127) * (0.85 / 128.0);
    float markerLayer = (zIndex < 128 ? float(zIndex + 1) : float(zIndex + 131)) + tie;

    gl_Position = vec4(map + vec2(isRight? 1 : -1, 1), MAP_DEPTH * (1.0 + markerLayer * DEPTH_STEP), 1);
    vertexColor = vec4(1);
    
    sphericalVertexDistance = 0;
    cylindricalVertexDistance = 0;
}
else if (texSize == vec2(256) && round(testColor.a * 255) == 3 && ((idTex & 0xffff) == 0x0200)) //Square border
{
#if !defined(GL_ARB_shader_draw_parameters) || defined(NO_PARAMS) //Checking color if GPU doesn't have extension
    idx = int(round(testColor.r * 255)) - 1;
    corner = corners[idx % 4];
#endif
    custom = 4;

    int meta = int(testColor.r*255-1) / 4;
    bool isRight = meta % 2 == 0;
    vec3 scaleData = round(texelFetch(Sampler0, uv + ivec2(0, 1 - corner.y * 2), 0).rgb * 255);
    int flags = int(scaleData.b);


    ivec2 stp = ivec2(round(UV0 * 256) - scaleData.xy * corner);

    //R = offset.x + 127
    //G = offset,y + 127
    //B = target map content size
    vec4 meta1 = round(texelFetch(Sampler0, stp + ivec2(0, 2), 0) * 255);
    
    float angle = -Color.b * 2 * PI;
    if ((flags & FL_ROTATE) != 0)
        angle += (flags & FL_INV_ROT) != 0 ? -yaw : yaw;

    vec2 size = scaleData.xy - vec2(2, 0);

    texCoord0 = UV0 + vec2(1 - corner.x * 2, 0) / texSize;

    box = vec4(stp + vec2(1, 0), size);
    b_meta = vec3(meta1.b, ((flags & FL_KEEP_CENTER) != 0) ? 1.0 : 0.0, 0);
    uvCoord = corner;

    int uiScale = 255 - int(round(Color.a * 255.0));
    #ifdef MAP_ABSOLUTE_SIZES
    vec2 mapSize = vec2(128.0 * ((uiScale > 0 && uiScale <= 16) ? float(uiScale) : autoScale));
    #else
    vec2 mapSize = MAP_SIZE;
    #endif

    vec2 map = (mat2_rotate_z(angle) * (corner - 0.5) * (size / 128.0) + 0.5 + (meta1.rg - 127)/128.0) * mapSize;

    if (isRight)
        map = map + MAP_OFFSET * vec2(-1, 1) - vec2(mapSize.x, 0) + vec2((126 - MAP_CONTENT_SIZE) / 256.0) * vec2(1,-1) * mapSize;
    else
        map = map + MAP_OFFSET + vec2(-(126 - MAP_CONTENT_SIZE) / 256.0) * mapSize;

    #ifdef MAP_ABSOLUTE_SIZES
    map *= vec2(2, -2) / ScreenSize;
    #else
    map *= vec2(1, -ProjMat[1][1]/ProjMat[0][0]);
    #endif

    int frameZ = int(round(Color.r * 255.0));
    float frameLayer = frameZ < 128 ? float(frameZ - 128) : float(frameZ + 2);

    gl_Position = vec4(map + vec2(isRight? 1 : -1, 1), MAP_DEPTH * (1.0 + frameLayer * DEPTH_STEP), 1);
    vertexColor = vec4(1);
    
    sphericalVertexDistance = 0;
    cylindricalVertexDistance = 0;
}
else if (texSize == vec2(256) && round(testColor.a * 255) == 3 && ((idTex & 0xffff) == 0x0300)) //Round border
{
#if !defined(GL_ARB_shader_draw_parameters) || defined(NO_PARAMS) //Checking color if GPU doesn't have extension
    idx = int(round(testColor.r * 255)) - 1;
    corner = corners[idx % 4];
#endif
    custom = 3;

    int meta = int(testColor.r*255-1) / 4;
    bool isRight = meta % 2 == 0;
    vec2 scaleData = round(texelFetch(Sampler0, uv + ivec2(1 - corner.x * 2, 0), 0).rg * 255) + 1;

    ivec2 stp = ivec2(round(UV0 * 256) - scaleData * corner);

    //R  = flags
    //GB = total length
    vec4 meta1 = round(texelFetch(Sampler0, stp + ivec2(2, 0), 0) * 255);
    
    //G = inner offset
    vec4 meta2 = round(texelFetch(Sampler0, stp + ivec2(3, 0), 0) * 255);
    float lenData = meta1.g * 0x100 + meta1.b;
    vec2 widthData = meta2.gb;
    int flags = int(meta1.r);

    int partCount = int(ceil(lenData / 256));
    float width = ((scaleData.y - 2) / partCount) - meta2.g;

    b_meta = vec3(lenData, widthData);

    uvCoord = (corner - 0.5) * (1 + width / 4.0) * (128.0 / MAP_CONTENT_SIZE);

    float angle = Color.b * 2 * PI;

    if ((flags & FL_ROTATE) != 0)
        angle -= (flags & FL_INV_ROT) != 0 ? -yaw : yaw;

    uvCoord = mat2_rotate_z(angle) * uvCoord;

    box = vec4(stp + vec2(0, 1), scaleData - vec2(0, 2));    

    int uiScale = 255 - int(round(Color.a * 255.0));
    #ifdef MAP_ABSOLUTE_SIZES
    vec2 mapSize = vec2(128.0 * ((uiScale > 0 && uiScale <= 16) ? float(uiScale) : autoScale));
    #else
    vec2 mapSize = MAP_SIZE;
    #endif

    vec2 map = (corner * (1 + width / 4.0) - width / 8.0) * mapSize;

    if (isRight)
        map = map + MAP_OFFSET * vec2(-1, 1) - vec2(mapSize.x, 0) + vec2((126 - MAP_CONTENT_SIZE) / 256.0) * vec2(1,-1) * mapSize;
    else
        map = map + MAP_OFFSET + vec2(-(126 - MAP_CONTENT_SIZE) / 256.0) * mapSize;

    #ifdef MAP_ABSOLUTE_SIZES
    map *= vec2(2, -2) / ScreenSize;
    #else
    map *= vec2(1, -ProjMat[1][1]/ProjMat[0][0]);
    #endif

    int frameZ = int(round(Color.r * 255.0));
    float frameLayer = frameZ < 128 ? float(frameZ - 128) : float(frameZ + 2);

    gl_Position = vec4(map + vec2(isRight? 1 : -1, 1), MAP_DEPTH * (1.0 + frameLayer * DEPTH_STEP), 1);
    vertexColor = vec4(1);
    
    sphericalVertexDistance = 0;
    cylindricalVertexDistance = 0;
}
