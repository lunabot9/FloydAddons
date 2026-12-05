#version 330
uniform sampler2D InSampler;
layout(std140) uniform SamplerInfo { vec2 OutSize; vec2 InSize; };
layout(std140) uniform OutlineStyle { vec4 Settings; }; // width, aura, interior tint, opacity
layout(std140) uniform GlowControl { vec4 Glow; };
in vec2 texCoord;
out vec4 fragColor;
void main() {
    vec4 center = texture(InSampler, texCoord);
    vec3 color = center.rgb * center.a;
    float weight = center.a;
    float edge = 0.0;
    float aura = 0.0;
    // Bilinear mask coverage smooths diagonals without mixing the color with black.
    for (int y=-2; y<=2; ++y) for (int x=-2; x<=2; ++x) {
        float kernel = clamp(Settings.x + 0.75 - length(vec2(x,y)), 0.0, 1.0);
        vec4 s = texture(InSampler, texCoord + vec2(x,y)/InSize);
        float a = s.a * kernel;
        edge = max(edge, a);
        color += s.rgb * a;
        weight += a;
    }
    float strength = Settings.y > 0.8 ? Glow.x : 1.0;
    if (Settings.y > 0.0) {
        for (int i=0; i<8; ++i) {
            float angle = float(i) * 0.7853981634;
            vec2 dir = vec2(cos(angle), sin(angle));
            vec4 nearMask = texture(InSampler, texCoord + dir*(2.0+0.8*strength)/InSize);
            vec4 farMask = texture(InSampler, texCoord + dir*(2.5+2.0*strength)/InSize);
            aura += nearMask.a*0.10 + farMask.a*0.025;
            color += nearMask.rgb*nearMask.a*0.12 + farMask.rgb*farMask.a*0.03;
            weight += nearMask.a*0.12 + farMask.a*0.03;
        }
    }
    float exterior = max(edge, aura*Settings.y*strength) * (1.0-step(0.001,center.a));
    float alpha = clamp(exterior + center.a*Settings.z, 0.0, 1.0) * Settings.w;
    fragColor = vec4(color/max(weight,0.0001), alpha);
}
