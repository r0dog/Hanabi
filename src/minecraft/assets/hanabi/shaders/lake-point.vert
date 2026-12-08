#version 120
// One firework particle: a capsule from where it was last frame to where it is now, so trails are continuous lines.
// gl_Vertex = position xyz, corner x.  gl_MultiTexCoord0 = previous position xyz, corner y.
// gl_MultiTexCoord1 = colour rgb, size.  gl_MultiTexCoord2.x = trail strength.
uniform float uAspect, uT, uHyN, uPx, uGain, uSize, uTrailMode; uniform vec2 uRes;
varying vec3 vCol; varying vec4 vL;
void main(){
  vec3 aPos = gl_Vertex.xyz, aPrev = gl_MultiTexCoord0.xyz;
  vec2 aCorner = vec2(gl_Vertex.w, gl_MultiTexCoord0.w);
  vec4 aCol = gl_MultiTexCoord1;
  float z0 = max(aPos.z, .1), z1 = max(aPrev.z, .1);
  vec2 p0 = (vec2(aPos.x/(z0*uAspect*uT), uHyN+aPos.y/(z0*uT))*.5+.5)*uRes;
  vec2 p1 = (vec2(aPrev.x/(z1*uAspect*uT), uHyN+aPrev.y/(z1*uT))*.5+.5)*uRes;
  vec2 d = p0-p1; float len = length(d);
  vec2 dir = len > 1e-3 ? d/len : vec2(0., 1.);
  float w = aCol.a*uPx/z0*uSize*.5;
  float hw = max(w, .8);
  float along = aCorner.y > 0. ? len+hw : -hw;
  vec2 pos = p1+dir*along+vec2(-dir.y, dir.x)*aCorner.x*hw;
  vL = vec4(aCorner.x*hw, along, len, hw);
  vCol = aCol.rgb*uGain*mix(1., gl_MultiTexCoord2.x, uTrailMode)*min(1., w/hw);
  gl_Position = vec4(pos/uRes*2.-1., 0., 1.);
}
