/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gpu

import io.github.yuroyami.kiteplot.three.Frame3D
import io.github.yuroyami.kiteplot.three.Renderer3D
import io.github.yuroyami.kiteplot.three.Shapes3D
import kotlin.js.JsAny
import kotlin.js.js

public actual fun gpuRenderer(): Renderer3D? = WebGlRenderer.takeIf { it.isReady() }

/** Draws into a canvas that is on no page, then reads the pixels. The page can use one thread only, so there is one context. */
internal object WebGlRenderer : Renderer3D {
    private var gl: JsAny? = null
    private var hasFailed = false

    /** The plots whose arrays are on the GPU, the last used one at the end. */
    private val held = ArrayList<Pair<Shapes3D, JsAny>>()

    fun isReady(): Boolean {
        val now = gl
        if (now != null && isLost(now)) {
            // The browser took the context with everything in it. The next one starts empty.
            held.clear()
            gl = null
        }
        if (gl == null && !hasFailed) {
            gl = newGl(MESH_VERTEX, CAPSULE_VERTEX, FRAGMENT, SCREEN_VERTEX, SCREEN_FRAGMENT, CLOUD_FRAGMENT)
            hasFailed = gl == null
        }
        return gl != null
    }

    override fun render(frame: Frame3D): IntArray? {
        if (!isReady()) return null
        val gl = gl ?: return null
        if (frame.shapes.volumes.any { maxOf(it.columns, it.rows, it.layers) > mostNodes(gl) }) return null
        val at = held.indexOfFirst { it.first === frame.shapes }
        val shapes = if (at >= 0) held.removeAt(at) else frame.shapes to upload(gl, frame.shapes)
        held += shapes
        if (held.size > MOST_HELD) free(gl, held.removeAt(0).second)
        val pixels = draw(gl, shapes.second, frame.width, frame.height, frame.pixelScale, frame.matrix.toJs(), frame.toward.toJs(), Frame3D.NEARER, frame.inverse.toJs()) ?: return null
        return IntArray(frame.width * frame.height) { read(pixels, it) }
    }

    private fun upload(gl: JsAny, shapes: Shapes3D): JsAny {
        val out = newList()
        for (m in shapes.meshes) if (m.indices.isNotEmpty()) {
            addMesh(gl, out, m.positions.toJs(), m.normals?.toJs(), m.colors.toJs(), m.indices.toJs(), m.colors.any { it ushr 24 == 255 }, m.colors.any { it ushr 24 < 255 })
        }
        // A point is a line whose ends are at the same place.
        for (p in shapes.points) if (p.colors.isNotEmpty()) {
            val ends = newFloats(p.colors.size * 6)
            for (i in p.colors.indices) for (k in 0 until 6) write(ends, i * 6 + k, p.positions[i * 3 + k % 3])
            addCapsules(gl, out, ends, p.colors.toJs(), p.size, p.colors.any { it ushr 24 == 255 }, p.colors.any { it ushr 24 < 255 })
        }
        for (l in shapes.lines) if (l.positions.isNotEmpty()) {
            val colors = IntArray(l.positions.size / 6) { l.color }
            addCapsules(gl, out, l.positions.toJs(), colors.toJs(), l.width, l.color ushr 24 == 255, l.color ushr 24 < 255)
        }
        for (v in shapes.volumes) {
            // Empty space is a value of zero with a weight of zero, so a mix of both kinds of nodes can leave it out.
            val nodes = newFloats(v.places.size * 2)
            v.places.forEachIndexed { i, place -> if (!place.isNaN()) { write(nodes, i * 2, place); write(nodes, i * 2 + 1, 1f) } }
            val table = newFloats(256 * 4)
            for (i in 0 until 256) {
                for (k in 0 until 3) write(table, i * 4 + k, (v.colors[i] ushr (16 - k * 8) and 255) / 255f)
                write(table, i * 4 + 3, v.opacities[i])
            }
            addVolume(gl, out, nodes, v.columns, v.rows, v.layers, table, v.low.toJs(), v.high.toJs(), v.step)
        }
        return out
    }

    private const val MOST_HELD = 8
}

private fun FloatArray.toJs(): JsAny = newFloats(size).also { for (i in indices) write(it, i, this[i]) }
private fun IntArray.toJs(): JsAny = newInts(size).also { for (i in indices) write(it, i, this[i]) }

private fun newFloats(size: Int): JsAny = js("new Float32Array(size)")
private fun newInts(size: Int): JsAny = js("new Int32Array(size)")
private fun newList(): JsAny = js("[]")
private fun write(array: JsAny, at: Int, value: Float): Unit = js("{ array[at] = value; }")
private fun write(array: JsAny, at: Int, value: Int): Unit = js("{ array[at] = value; }")
private fun read(array: JsAny, at: Int): Int = js("array[at]")
private fun mostNodes(gl: JsAny): Int = js("gl.getParameter(gl.MAX_3D_TEXTURE_SIZE)")
private fun isLost(gl: JsAny): Boolean = js("gl.isContextLost()")

// The colors are ARGB numbers. In the memory of every browser their bytes are blue, green, red, alpha.
private const val MESH_VERTEX = """#version 300 es
layout(location = 0) in vec3 place;
layout(location = 1) in vec3 normalIn;
layout(location = 2) in vec4 colorIn;
uniform mat4 matrix;
out vec3 normal;
out vec4 color;
void main() {
    gl_Position = matrix * vec4(place, 1.0);
    normal = normalIn;
    color = colorIn.zyxw;
}"""

// A corner of a circle that goes to the start or to the end of a line. All corners of one end have the depth of that end.
private const val CAPSULE_VERTEX = """#version 300 es
layout(location = 0) in vec2 corner;
layout(location = 1) in vec3 start;
layout(location = 2) in vec3 end;
layout(location = 3) in vec4 colorIn;
uniform mat4 matrix;
uniform vec2 halfSize;
uniform float radius;
uniform float nearer;
out vec3 normal;
out vec4 color;
void main() {
    vec4 a = matrix * vec4(start, 1.0);
    vec4 b = matrix * vec4(end, 1.0);
    vec3 from = a.xyz / a.w;
    vec3 to = b.xyz / b.w;
    vec2 along = (to.xy - from.xy) * halfSize;
    float size = length(along);
    along = size > 0.0001 ? along / size : vec2(1.0, 0.0);
    vec2 across = vec2(-along.y, along.x);
    vec3 at = corner.x < 0.0 ? from : to;
    gl_Position = vec4(at.xy + (along * corner.x + across * corner.y) * radius / halfSize, at.z - nearer, 1.0);
    normal = vec3(0.0);
    color = colorIn.zyxw;
}"""

// The light is the one of the plots without a GPU, here for each pixel.
private const val FRAGMENT = """#version 300 es
precision highp float;
in vec3 normal;
in vec4 color;
uniform vec3 toward;
uniform int part;
layout(location = 0) out vec4 sum;
layout(location = 1) out vec4 weight;
void main() {
    bool solid = color.a > 0.998;
    if ((part == 0) != solid) discard;
    vec3 c = color.rgb;
    float size = length(normal);
    if (size > 0.0) {
        float facing = min(abs(dot(normal, toward)) / size, 1.0);
        float shine = 0.12 * pow(facing, 30.0);
        c = c * (0.5 + 0.5 * facing) * (1.0 - shine) + shine;
    }
    float w = part == 2 ? exp2(8.0 * (1.0 - gl_FragCoord.z)) : 1.0;
    sum = vec4(c * color.a * w, part == 0 ? 1.0 : color.a);
    weight = vec4(color.a * w);
}"""

private const val SCREEN_VERTEX = """#version 300 es
void main() {
    gl_Position = vec4(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0, 0.0, 1.0);
}"""

// Puts the see-through marks over the solid ones, then writes the rows from the top as ARGB numbers with straight alpha.
private const val SCREEN_FRAGMENT = """#version 300 es
precision highp float;
uniform sampler2D solid;
uniform sampler2D sum;
uniform sampler2D weight;
uniform sampler2D cloud;
uniform bool hasCloud;
uniform bool mixes;
uniform int height;
out vec4 result;
void main() {
    ivec2 at = ivec2(int(gl_FragCoord.x), height - 1 - int(gl_FragCoord.y));
    vec4 c = texelFetch(solid, at, 0);
    if (hasCloud) {
        vec4 n = texelFetch(cloud, at, 0);
        c = n + c * (1.0 - n.a);
    }
    if (mixes) {
        vec4 s = texelFetch(sum, at, 0);
        float w = texelFetch(weight, at, 0).r;
        float a = 1.0 - s.a;
        c = vec4(s.rgb / max(w, 0.00001) * a, a) + c * (1.0 - a);
    }
    vec3 straight = c.a > 0.0 ? min(c.rgb / c.a, 1.0) : vec3(0.0);
    result = vec4(straight.bgr, c.a);
}"""

// A ray from the viewer to the nearest solid mark, with premultiplied alpha.
private const val CLOUD_FRAGMENT = """#version 300 es
precision highp float;
precision highp sampler3D;
uniform sampler3D nodes;
uniform sampler2D table;
uniform sampler2D depth;
uniform mat4 inverse;
uniform vec3 low;
uniform vec3 high;
uniform vec3 count;
uniform vec2 size;
uniform float stride;
out vec4 result;
vec3 place(vec3 at) {
    vec4 p = inverse * vec4(at, 1.0);
    return p.xyz / p.w;
}
void main() {
    vec2 at = gl_FragCoord.xy / size * 2.0 - 1.0;
    vec3 start = place(vec3(at, -1.0));
    vec3 way = place(vec3(at, texelFetch(depth, ivec2(gl_FragCoord.xy), 0).r * 2.0 - 1.0)) - start;
    way += vec3(lessThan(abs(way), vec3(1e-9))) * 1e-9;
    vec3 a = (low - start) / way;
    vec3 b = (high - start) / way;
    vec3 near = min(a, b);
    vec3 far = max(a, b);
    float from = max(max(near.x, near.y), max(near.z, 0.0));
    float to = min(min(far.x, far.y), min(far.z, 1.0));
    float part = stride / length(way);
    vec3 sum = vec3(0.0);
    float clear = 1.0;
    float t = from + part / 2.0;
    for (int i = 0; i < 2048; i++) {
        if (t >= to || clear < 0.01) break;
        vec3 p = (start + way * t - low) / (high - low);
        vec2 v = texture(nodes, (p * (count - 1.0) + 0.5) / count).rg;
        t += part;
        if (v.g < 0.5) continue;
        vec4 c = texelFetch(table, ivec2(int(min(v.r / v.g, 1.0) * 255.0 + 0.5), 0), 0);
        sum += c.rgb * c.a * clear;
        clear *= 1.0 - c.a;
    }
    result = vec4(sum, 1.0 - clear);
}"""

// The functions inside have other names than their Kotlin ones: Kotlin/JS gives a name that both use a new name on the outside only.

/** A context with its programs, or null without WebGL 2. */
private fun newGl(meshVertex: String, capsuleVertex: String, fragment: String, screenVertex: String, screenFragment: String, cloudFragment: String): JsAny? = js(
    """
    (function(meshCode, capsuleCode, markCode, coverCode, mixCode, cloudCode) {
        var canvas = typeof OffscreenCanvas !== 'undefined' ? new OffscreenCanvas(1, 1) : typeof document !== 'undefined' ? document.createElement('canvas') : null;
        var gl = canvas && canvas.getContext('webgl2', { antialias: false, depth: false, alpha: true });
        if (!gl) return null;
        var program = function(first, second) {
            var p = gl.createProgram();
            var add = function(kind, text) {
                var s = gl.createShader(kind);
                gl.shaderSource(s, text);
                gl.compileShader(s);
                gl.attachShader(p, s);
                gl.deleteShader(s);
                return s;
            };
            var shaders = [add(gl.VERTEX_SHADER, first), add(gl.FRAGMENT_SHADER, second)];
            gl.linkProgram(p);
            if (!gl.getProgramParameter(p, gl.LINK_STATUS)) {
                console.warn('KitePlot draws without the GPU: ' + gl.getProgramInfoLog(p) + shaders.map(function(s) { return gl.getShaderInfoLog(s) || ''; }).join(' '));
                return null;
            }
            var at = {};
            for (var i = 0; i < gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS); i++) {
                var name = gl.getActiveUniform(p, i).name;
                at[name] = gl.getUniformLocation(p, name);
            }
            return { program: p, at: at };
        };
        gl.kiteMesh = program(meshCode, markCode);
        gl.kiteCapsule = program(capsuleCode, markCode);
        gl.kiteScreen = program(coverCode, mixCode);
        gl.kiteCloud = program(coverCode, cloudCode);
        if (!gl.kiteCloud || !gl.kiteMesh || !gl.kiteCapsule || !gl.kiteScreen) return null;
        gl.kiteMixes = !!gl.getExtension('EXT_color_buffer_float');
        // The left half of the circle belongs to the start of a line and the right half to its end.
        var half = 16;
        var corners = [];
        for (var side = 0; side < 2; side++) for (var k = 0; k <= half; k++) {
            var turn = Math.PI * (k / half + (side === 0 ? 0.5 : 1.5));
            // Not quite zero, so the sign still names the side.
            var x = Math.cos(turn);
            corners.push(side === 0 ? Math.min(x, -0.000001) : Math.max(x, 0.000001), Math.sin(turn));
        }
        gl.kiteCorners = gl.createBuffer();
        gl.kiteCornerCount = corners.length / 2;
        gl.bindBuffer(gl.ARRAY_BUFFER, gl.kiteCorners);
        gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(corners), gl.STATIC_DRAW);
        gl.kiteEmpty = gl.createVertexArray();
        return gl;
    })(meshVertex, capsuleVertex, fragment, screenVertex, screenFragment, cloudFragment)
    """,
)

private fun addMesh(gl: JsAny, list: JsAny, places: JsAny, normals: JsAny?, colors: JsAny, indices: JsAny, hasSolid: Boolean, hasClear: Boolean): Unit = js(
    """
    {
        var array = gl.createVertexArray();
        var buffers = [];
        var fill = function(target, data) {
            var b = gl.createBuffer();
            buffers.push(b);
            gl.bindBuffer(target, b);
            gl.bufferData(target, data, gl.STATIC_DRAW);
        };
        gl.bindVertexArray(array);
        fill(gl.ARRAY_BUFFER, places);
        gl.enableVertexAttribArray(0);
        gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 0, 0);
        if (normals) {
            fill(gl.ARRAY_BUFFER, normals);
            gl.enableVertexAttribArray(1);
            gl.vertexAttribPointer(1, 3, gl.FLOAT, false, 0, 0);
        }
        fill(gl.ARRAY_BUFFER, colors);
        gl.enableVertexAttribArray(2);
        gl.vertexAttribPointer(2, 4, gl.UNSIGNED_BYTE, true, 0, 0);
        fill(gl.ELEMENT_ARRAY_BUFFER, indices);
        gl.bindVertexArray(null);
        list.push({ array: array, buffers: buffers, indices: indices.length, solid: hasSolid, clear: hasClear });
    }
    """,
)

private fun addCapsules(gl: JsAny, list: JsAny, ends: JsAny, colors: JsAny, width: Float, hasSolid: Boolean, hasClear: Boolean): Unit = js(
    """
    {
        var array = gl.createVertexArray();
        gl.bindVertexArray(array);
        gl.bindBuffer(gl.ARRAY_BUFFER, gl.kiteCorners);
        gl.enableVertexAttribArray(0);
        gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
        var places = gl.createBuffer();
        gl.bindBuffer(gl.ARRAY_BUFFER, places);
        gl.bufferData(gl.ARRAY_BUFFER, ends, gl.STATIC_DRAW);
        gl.enableVertexAttribArray(1);
        gl.vertexAttribPointer(1, 3, gl.FLOAT, false, 24, 0);
        gl.enableVertexAttribArray(2);
        gl.vertexAttribPointer(2, 3, gl.FLOAT, false, 24, 12);
        var paint = gl.createBuffer();
        gl.bindBuffer(gl.ARRAY_BUFFER, paint);
        gl.bufferData(gl.ARRAY_BUFFER, colors, gl.STATIC_DRAW);
        gl.enableVertexAttribArray(3);
        gl.vertexAttribPointer(3, 4, gl.UNSIGNED_BYTE, true, 0, 0);
        for (var i = 1; i < 4; i++) gl.vertexAttribDivisor(i, 1);
        gl.bindVertexArray(null);
        list.push({ array: array, buffers: [places, paint], count: colors.length, width: width, solid: hasSolid, clear: hasClear });
    }
    """,
)

private fun addVolume(gl: JsAny, list: JsAny, nodes: JsAny, columns: Int, rows: Int, layers: Int, table: JsAny, low: JsAny, high: JsAny, step: Float): Unit = js(
    """
    {
        var cube = gl.createTexture();
        gl.activeTexture(gl.TEXTURE0);
        gl.bindTexture(gl.TEXTURE_3D, cube);
        gl.texImage3D(gl.TEXTURE_3D, 0, gl.RG16F, columns, rows, layers, 0, gl.RG, gl.FLOAT, nodes);
        [gl.TEXTURE_WRAP_S, gl.TEXTURE_WRAP_T, gl.TEXTURE_WRAP_R].forEach(function(way) { gl.texParameteri(gl.TEXTURE_3D, way, gl.CLAMP_TO_EDGE); });
        gl.texParameteri(gl.TEXTURE_3D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
        gl.texParameteri(gl.TEXTURE_3D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
        var paint = gl.createTexture();
        gl.bindTexture(gl.TEXTURE_2D, paint);
        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA32F, 256, 1, 0, gl.RGBA, gl.FLOAT, table);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
        list.push({ cube: cube, paint: paint, nodeCount: [columns, rows, layers], low: low, high: high, stride: step, buffers: [], array: null });
    }
    """,
)

private fun free(gl: JsAny, list: JsAny): Unit = js(
    """
    {
        list.forEach(function(s) {
            gl.deleteVertexArray(s.array);
            s.buffers.forEach(function(b) { gl.deleteBuffer(b); });
            if (s.cube) {
                gl.deleteTexture(s.cube);
                gl.deleteTexture(s.paint);
            }
        });
    }
    """,
)

/** The pixels as an Int32Array, or null when the picture is too large or the context is gone. */
private fun draw(gl: JsAny, shapes: JsAny, width: Int, height: Int, pixelScale: Float, matrix: JsAny, toward: JsAny, nearer: Float, inverse: JsAny): JsAny? = js(
    """
    (function(g, marks, columns, rows, scale, clip, light, lift, back) {
        var most = Math.min(g.getParameter(g.MAX_RENDERBUFFER_SIZE), g.getParameter(g.MAX_TEXTURE_SIZE));
        if (columns > most || rows > most) return null;
        var t = g.kiteTargets;
        if (!t || t.width !== columns || t.height !== rows) {
            if (t) t.drop();
            var made = [];
            t = g.kiteTargets = { width: columns, height: rows, drop: function() { made.forEach(function(f) { f(); }); } };
            var samples = function(format) { return Math.min(4, (g.getInternalformatParameter(g.RENDERBUFFER, format, g.SAMPLES) || [0])[0] || 0); };
            var count = g.kiteMixes ? Math.min(samples(g.RGBA8), samples(g.RGBA16F), samples(g.R16F)) : samples(g.RGBA8);
            var layer = function(format) {
                var b = g.createRenderbuffer();
                made.push(function() { g.deleteRenderbuffer(b); });
                g.bindRenderbuffer(g.RENDERBUFFER, b);
                g.renderbufferStorageMultisample(g.RENDERBUFFER, count, format, columns, rows);
                return b;
            };
            var texture = function(format) {
                var x = g.createTexture();
                made.push(function() { g.deleteTexture(x); });
                g.bindTexture(g.TEXTURE_2D, x);
                g.texStorage2D(g.TEXTURE_2D, 1, format, columns, rows);
                g.texParameteri(g.TEXTURE_2D, g.TEXTURE_MIN_FILTER, g.NEAREST);
                g.texParameteri(g.TEXTURE_2D, g.TEXTURE_MAG_FILTER, g.NEAREST);
                return x;
            };
            var frame = function() {
                var f = g.createFramebuffer();
                made.push(function() { g.deleteFramebuffer(f); });
                g.bindFramebuffer(g.FRAMEBUFFER, f);
                return f;
            };
            // Drawn with four samples for each pixel, then resolved into a texture of the same format.
            var pair = function(format, depth) {
                var p = { drawn: frame(), resolved: null, texture: null };
                g.framebufferRenderbuffer(g.FRAMEBUFFER, g.COLOR_ATTACHMENT0, g.RENDERBUFFER, layer(format));
                if (depth) g.framebufferRenderbuffer(g.FRAMEBUFFER, g.DEPTH_ATTACHMENT, g.RENDERBUFFER, depth);
                p.texture = texture(format);
                p.resolved = frame();
                g.framebufferTexture2D(g.FRAMEBUFFER, g.COLOR_ATTACHMENT0, g.TEXTURE_2D, p.texture, 0);
                return p;
            };
            var depth = layer(g.DEPTH_COMPONENT24);
            t.solid = pair(g.RGBA8, depth);
            // The ray of a cloud ends at the depth of the solid marks.
            t.depth = texture(g.DEPTH_COMPONENT24);
            g.bindFramebuffer(g.FRAMEBUFFER, t.solid.resolved);
            g.framebufferTexture2D(g.FRAMEBUFFER, g.DEPTH_ATTACHMENT, g.TEXTURE_2D, t.depth, 0);
            t.cloudPicture = texture(g.RGBA8);
            t.cloud = frame();
            g.framebufferTexture2D(g.FRAMEBUFFER, g.COLOR_ATTACHMENT0, g.TEXTURE_2D, t.cloudPicture, 0);
            if (g.kiteMixes) {
                t.sum = pair(g.RGBA16F, null);
                t.weight = pair(g.R16F, null);
                t.both = frame();
                var one = function(from, at) {
                    g.bindFramebuffer(g.FRAMEBUFFER, from);
                    var b = g.getFramebufferAttachmentParameter(g.FRAMEBUFFER, g.COLOR_ATTACHMENT0, g.FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
                    g.bindFramebuffer(g.FRAMEBUFFER, t.both);
                    g.framebufferRenderbuffer(g.FRAMEBUFFER, at, g.RENDERBUFFER, b);
                };
                one(t.sum.drawn, g.COLOR_ATTACHMENT0);
                one(t.weight.drawn, g.COLOR_ATTACHMENT1);
                g.framebufferRenderbuffer(g.FRAMEBUFFER, g.DEPTH_ATTACHMENT, g.RENDERBUFFER, depth);
                g.drawBuffers([g.COLOR_ATTACHMENT0, g.COLOR_ATTACHMENT1]);
                if (g.checkFramebufferStatus(g.FRAMEBUFFER) !== g.FRAMEBUFFER_COMPLETE) t.both = null;
            }
            t.result = frame();
            g.framebufferTexture2D(g.FRAMEBUFFER, g.COLOR_ATTACHMENT0, g.TEXTURE_2D, texture(g.RGBA8), 0);
            t.pixels = new Int32Array(columns * rows);
        }
        // Part 0 is the solid pixels, part 1 mixes in the order of the marks and part 2 sums for the mix by depth.
        var pass = function(part) {
            [g.kiteMesh, g.kiteCapsule].forEach(function(p) {
                g.useProgram(p.program);
                g.uniformMatrix4fv(p.at.matrix, false, clip);
                g.uniform3fv(p.at.toward, light);
                g.uniform1i(p.at.part, part);
            });
            g.uniform2f(g.kiteCapsule.at.halfSize, columns / 2, rows / 2);
            g.uniform1f(g.kiteCapsule.at.nearer, lift);
            marks.forEach(function(s) {
                if (s.cube || !(part === 0 ? s.solid : s.clear)) return;
                g.bindVertexArray(s.array);
                if (s.indices) {
                    g.useProgram(g.kiteMesh.program);
                    g.drawElements(g.TRIANGLES, s.indices, g.UNSIGNED_INT, 0);
                } else {
                    g.useProgram(g.kiteCapsule.program);
                    g.uniform1f(g.kiteCapsule.at.radius, s.width * scale / 2);
                    g.drawArraysInstanced(g.TRIANGLE_FAN, 0, g.kiteCornerCount, s.count);
                }
            });
        };
        var resolve = function(p) {
            g.bindFramebuffer(g.READ_FRAMEBUFFER, p.drawn);
            g.bindFramebuffer(g.DRAW_FRAMEBUFFER, p.resolved);
            g.blitFramebuffer(0, 0, columns, rows, 0, 0, columns, rows, p === t.solid ? g.COLOR_BUFFER_BIT | g.DEPTH_BUFFER_BIT : g.COLOR_BUFFER_BIT, g.NEAREST);
        };
        var hasClear = marks.some(function(s) { return s.clear; });
        g.viewport(0, 0, columns, rows);
        g.disable(g.BLEND);
        g.enable(g.DEPTH_TEST);
        g.depthFunc(g.LEQUAL);
        g.depthMask(true);
        g.bindFramebuffer(g.FRAMEBUFFER, t.solid.drawn);
        g.clearColor(0, 0, 0, 0);
        g.clear(g.COLOR_BUFFER_BIT | g.DEPTH_BUFFER_BIT);
        pass(0);
        if (hasClear) {
            g.enable(g.BLEND);
            g.depthMask(false);
            if (t.both) {
                g.bindFramebuffer(g.FRAMEBUFFER, t.both);
                g.clearBufferfv(g.COLOR, 0, [0, 0, 0, 1]);
                g.clearBufferfv(g.COLOR, 1, [0, 0, 0, 0]);
                g.blendFuncSeparate(g.ONE, g.ONE, g.ZERO, g.ONE_MINUS_SRC_ALPHA);
                pass(2);
                resolve(t.sum);
                resolve(t.weight);
            } else {
                g.blendFunc(g.ONE, g.ONE_MINUS_SRC_ALPHA);
                pass(1);
            }
            g.disable(g.BLEND);
            g.depthMask(true);
        }
        resolve(t.solid);
        g.disable(g.DEPTH_TEST);
        var volumes = marks.filter(function(s) { return s.cube; });
        if (volumes.length) {
            var cloud = g.kiteCloud;
            g.bindFramebuffer(g.FRAMEBUFFER, t.cloud);
            g.clearColor(0, 0, 0, 0);
            g.clear(g.COLOR_BUFFER_BIT);
            g.enable(g.BLEND);
            g.blendFunc(g.ONE, g.ONE_MINUS_SRC_ALPHA);
            g.useProgram(cloud.program);
            g.bindVertexArray(g.kiteEmpty);
            g.uniform1i(cloud.at.nodes, 0);
            g.uniform1i(cloud.at.table, 1);
            g.uniform1i(cloud.at.depth, 2);
            g.uniformMatrix4fv(cloud.at.inverse, false, back);
            g.uniform2f(cloud.at.size, columns, rows);
            g.activeTexture(g.TEXTURE2);
            g.bindTexture(g.TEXTURE_2D, t.depth);
            volumes.forEach(function(s) {
                g.activeTexture(g.TEXTURE1);
                g.bindTexture(g.TEXTURE_2D, s.paint);
                g.activeTexture(g.TEXTURE0);
                g.bindTexture(g.TEXTURE_3D, s.cube);
                g.uniform3fv(cloud.at.low, s.low);
                g.uniform3fv(cloud.at.high, s.high);
                g.uniform3fv(cloud.at.count, s.nodeCount);
                g.uniform1f(cloud.at.stride, s.stride);
                g.drawArrays(g.TRIANGLES, 0, 3);
            });
            g.disable(g.BLEND);
        }
        g.bindFramebuffer(g.FRAMEBUFFER, t.result);
        var screen = g.kiteScreen;
        g.useProgram(screen.program);
        [t.solid.texture, (t.sum || t.solid).texture, (t.weight || t.solid).texture, t.cloudPicture].forEach(function(picture, i) {
            g.activeTexture(g.TEXTURE0 + i);
            g.bindTexture(g.TEXTURE_2D, picture);
        });
        g.activeTexture(g.TEXTURE0);
        g.uniform1i(screen.at.solid, 0);
        g.uniform1i(screen.at.sum, 1);
        g.uniform1i(screen.at.weight, 2);
        g.uniform1i(screen.at.cloud, 3);
        g.uniform1i(screen.at.hasCloud, volumes.length ? 1 : 0);
        g.uniform1i(screen.at.mixes, hasClear && t.both ? 1 : 0);
        g.uniform1i(screen.at.height, rows);
        g.bindVertexArray(g.kiteEmpty);
        g.drawArrays(g.TRIANGLES, 0, 3);
        g.bindVertexArray(null);
        g.readPixels(0, 0, columns, rows, g.RGBA, g.UNSIGNED_BYTE, new Uint8Array(t.pixels.buffer));
        return g.getError() === g.NO_ERROR && !g.isContextLost() ? t.pixels : null;
    })(gl, shapes, width, height, pixelScale, matrix, toward, nearer, inverse)
    """,
)
