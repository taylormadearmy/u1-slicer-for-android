#version 300 es
precision highp float;

in vec3 color;
out vec4 fragment_color;
uniform bool future_layer;

void main() {
  // Screen-door transparency gives every future layer the same coverage.
  // Many overlapping toolpaths therefore never hide the printed section.
  if (future_layer) {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    if ((pixel.x + 2 * pixel.y) % 5 != 0) discard;
    fragment_color = vec4(0.38, 0.72, 0.92, 1.0);
    return;
  }
  fragment_color = vec4(color, 1.0);
}
