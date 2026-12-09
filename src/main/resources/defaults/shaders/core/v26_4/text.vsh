#version 330
#extension GL_ARB_separate_shader_objects : require

#define UNREL_ID
#define NO_PARAMS
#define ADD_SHIFT

#define MAP_DEPTH 0.9999
#define MARKER_DEPTH 0.9999

#include <nminimap:config.glsl>

#ifdef AFFECTED_BY_FOG_AND_LIGHT
#include <minecraft:fog.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <minecraft:globals.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
#ifdef AFFECTED_BY_FOG_AND_LIGHT
layout(location = 3) in ivec2 UV2;
#endif

#ifdef AFFECTED_BY_FOG_AND_LIGHT
uniform sampler2D Sampler0;
uniform sampler2D Sampler2;
layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
#endif

layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;

layout(location = 4) flat out int custom;
layout(location = 5) out vec2 uvCoord;
layout(location = 6) flat out vec3 b_meta;
layout(location = 7) flat out vec4 box;

#ifdef AFFECTED_BY_FOG_AND_LIGHT
#include <nminimap:vertex_utils.glsl>
#endif

void main() {
    custom = 0;
    uvCoord = vec2(0);
    b_meta = vec3(0);
    box = vec4(0);

    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

#ifdef AFFECTED_BY_FOG_AND_LIGHT
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    vertexColor = Color * sample_lightmap(Sampler2, UV2);

    #include <nminimap:vertex_body.glsl>
#else
    vertexColor = Color;
#endif
    texCoord0 = UV0;
}
