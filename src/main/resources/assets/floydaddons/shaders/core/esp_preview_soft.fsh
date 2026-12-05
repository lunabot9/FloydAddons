#version 330
uniform sampler2D Sampler0;
in vec2 texCoord0;
in vec4 vertexColor;
out vec4 fragColor;
void main() {
    vec2 texel = 1.0 / vec2(textureSize(Sampler0,0));
    vec4 base = texture(Sampler0,texCoord0);
    float edge=0.0, aura=0.0;
    for(int y=-2;y<=2;y++) for(int x=-2;x<=2;x++) {
        float kernel=clamp(1.25+0.75-length(vec2(x,y)),0.0,1.0);
        edge=max(edge,texture(Sampler0,texCoord0+vec2(x,y)*texel).a*kernel);
    }
    for(int i=0;i<8;i++) {
        float a=float(i)*0.7853981634; vec2 dir=vec2(cos(a),sin(a));
        aura+=texture(Sampler0,texCoord0+dir*2.8*texel).a*0.10+texture(Sampler0,texCoord0+dir*4.5*texel).a*0.025;
    }
    float outside=max(edge,aura*0.35)*(1.0-base.a)*vertexColor.a;
    vec3 body=mix(base.rgb,vertexColor.rgb*base.a,0.035);
    fragColor=vec4(body+vertexColor.rgb*outside,base.a+outside);
}
