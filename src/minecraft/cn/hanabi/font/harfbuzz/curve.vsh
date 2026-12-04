uniform vec2 viewport;
out vec2 uv;
flat out int glyphOffset;
out vec4 tint;

void main() {
    vec2 position = gl_Vertex.xy;
    uv = gl_MultiTexCoord0.xy;
    glyphOffset = int(gl_MultiTexCoord0.z);
    if (glyphOffset >= 0) {
        // Convert the half-pixel expansion back to font units, including the italic shear.
        float unitsPerPixel = gl_MultiTexCoord0.w;
        float shear = gl_MultiTexCoord1.z;
        vec4 inverseTransform = vec4(unitsPerPixel, unitsPerPixel * shear, 0.0, -unitsPerPixel);
        hb_gpu_dilate(position, uv, gl_MultiTexCoord1.xy, inverseTransform, gl_ModelViewProjectionMatrix, viewport);
    }
    gl_Position = gl_ModelViewProjectionMatrix * vec4(position, 0.0, 1.0);
    tint = gl_Color;
}
