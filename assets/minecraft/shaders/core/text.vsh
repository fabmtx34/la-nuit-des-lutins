#version 330
#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#define LIT_WORLD
#moj_import <minecraft:sample_lightmap.glsl>
#moj_import <minecraft:fog.glsl>
uniform sampler2D Sampler2;
in ivec2 UV2;
out float cylindricalVertexDistance;
out float sphericalVertexDistance;
#endif

in vec2 UV0;
in vec4 Color;
in vec3 Position;
out vec2 texCoord0;
out vec4 vertexColor;

#ifdef IS_GUI
// Only the nine custom HUD tints and their explicit shadow use this anchor.
bool lutinsInk(vec3 rgb) {
    ivec3 c = ivec3(round(rgb * 255.0));
    int tag = c.r * 65536 + c.g * 256 + c.b;
    return tag == 0xfff9e7 || tag == 0xff6564 || tag == 0x62ee8a ||
           tag == 0xdd86fe || tag == 0xffc14b || tag == 0x7fd3fe ||
           tag == 0xc1bfd2 || tag == 0xff9b3d || tag == 0xfff25c ||
           tag == 0x181327;
}
#endif

void main() {
    texCoord0 = UV0;
    vertexColor = Color;
    vec4 view = ModelViewMat * vec4(Position, 1.);
    gl_Position = ProjMat * view;
#ifdef IS_GUI
    if (lutinsInk(Color.rgb)) {
        vec2 unit = vec2(ProjMat[0][0], ProjMat[1][1]);
        vec2 extent = round(2.0 / abs(unit));
        // The text was laid out for a 426 x 240 canvas, relative to bottom centre.
        vec2 moveBy = vec2(ceil(extent.x * .5) - 213., 240. - extent.y);
        gl_Position.xy += moveBy * unit * gl_Position.w;
    }
#endif
#ifdef LIT_WORLD
    vertexColor *= sample_lightmap(Sampler2, UV2);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    sphericalVertexDistance = fog_spherical_distance(Position);
#endif
}
