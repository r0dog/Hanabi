in vec2 uv;
flat in int glyphOffset;
in vec4 tint;
out vec4 result;

void main() {
    float coverage = glyphOffset < 0 ? 1.0 : hb_gpu_draw(uv, uint(glyphOffset));
    if (coverage <= 0.0) discard;
    result = vec4(tint.rgb, tint.a * coverage);
}
