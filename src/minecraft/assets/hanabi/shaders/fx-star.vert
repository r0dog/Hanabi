#version 120
// World effects: the stars of one firework layer, each a ribbon along where it has just been.
// Nothing is simulated: where a star is at any time follows from its direction, speed, drag and fall,
// so its trail is the same curve a moment earlier and stays one fine continuous line.
// gl_Vertex = the star's number, how far back along the trail (0 head .. 1 tail), side (-1, 1).
uniform vec3 uOrigin;      // the burst, from the camera's place
uniform float uAge;        // seconds since the burst
uniform vec4 uMotion;      // speed, drag, fall, life
uniform vec4 uLook;        // trail in seconds, width in blocks, kind (0 star, 1 flickering, 2 crackles at the end), gain
uniform vec4 uShell;       // stars, shape (0 sphere, 1 ring, 2 palm, 3 straight up), seed, how much speeds differ
uniform mat3 uTurn;        // how the shell is turned
uniform vec3 uColor, uEmber;
uniform vec2 uView;        // viewport in pixels
varying vec3 vColor; varying float vSide;
float rnd(float i, float k){ return fract(sin(i*12.9898+k*78.233+uShell.z)*43758.5453); }
vec3 direction(float i){
  if (uShell.y > 2.5) return uTurn*vec3(0., 1., 0.);
  if (uShell.y > .5 && uShell.y < 1.5) { float a = i/uShell.x*6.2831853; return uTurn*vec3(cos(a), 0., sin(a)); }
  // Fibonacci sphere: evenly spread, so a burst is a clean shell and not a cloud
  float y = 1.-2.*(i+.5)/uShell.x, r = sqrt(max(1.-y*y, 0.)), p = i*2.39996323;
  vec3 d = uTurn*vec3(r*cos(p), y, r*sin(p));
  if (uShell.y > 1.5) d = normalize(vec3(d.x, abs(d.y)*.7+.18, d.z));
  return d;
}
vec3 at(vec3 dir, float speed, float t){
  float k = uMotion.y;
  if (k < .01) return dir*speed*t-vec3(0., .5*uMotion.z*t*t, 0.);
  float e = (1.-exp(-k*t))/k;
  return dir*speed*e-vec3(0., uMotion.z*(t-e)/k, 0.);
}
void main(){
  float i = gl_Vertex.x, back = gl_Vertex.y, side = gl_Vertex.z;
  vec3 dir = direction(i);
  float life = uMotion.w*(.9+.18*rnd(i, 1.)), speed = uMotion.x*(1.-uShell.w*rnd(i, 2.));
  float head = min(uAge, life);
  float t = max(head-back*uLook.x, 0.);
  vec4 c0 = gl_ModelViewProjectionMatrix*vec4(uOrigin+at(dir, speed, t), 1.);
  vec4 c1 = gl_ModelViewProjectionMatrix*vec4(uOrigin+at(dir, speed, t+.02), 1.);
  float x = clamp(uAge/life, 0., 1.);
  // bright at the head, then a long faint tail
  float tail = exp(-back*3.4)*(1.-back);
  float bright = (1.-smoothstep(.6, 1., x))*tail;
  // past its life the head is out and what is left of the trail dies away
  if (uAge > life) bright = .25*max(1.-(uAge-life)/max(uLook.x, 1e-3), 0.)*tail;
  if (uLook.z > .5 && uLook.z < 1.5) bright *= .3+.7*step(.45, fract(rnd(i, 3.)*17.+uAge*(7.+rnd(i, 4.)*6.)));
  vec3 col = mix(uColor, uEmber, smoothstep(.25, .95, x));
  if (uLook.z > 1.5) {
    float crackle = smoothstep(.78, .9, x)*step(.5, fract(rnd(i, 3.)*31.+uAge*23.));
    col = mix(col, vec3(1.7), crackle);
    bright = max(bright, crackle*(1.-back)*step(uAge, life));
  }
  if (c0.w < .05 || c1.w < .05 || uAge < 0.) { gl_Position = vec4(2., 2., 2., 1.); vColor = vec3(0.); vSide = 0.; return; }
  vec2 d = (c1.xy/c1.w-c0.xy/c0.w)*uView;
  float len = length(d);
  vec2 along = len > 1e-4 ? d/len : vec2(0., 1.);
  // pixels; a star close to the camera stays a fine line
  float wide = min(uLook.y*gl_ProjectionMatrix[1][1]*uView.y*.5/c0.w, 4.*uView.y/1080.);
  float half = max(wide*.5, .9);
  vec2 ndc = c0.xy/c0.w+vec2(-along.y, along.x)*side*half*2./uView;
  // the far plane never cuts it off; the terrain still hides it
  gl_Position = vec4(ndc*c0.w, min(c0.z, c0.w*.99999), c0.w);
  vColor = col*uLook.w*1.5*bright*min(1., wide*.5/half);
  vSide = side;
}
