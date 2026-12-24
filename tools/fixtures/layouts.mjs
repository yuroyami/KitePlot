// Writes the layouts of d3-hierarchy and d3-sankey for random trees and flows:
//   kiteplot-hierarchy/test/fixtures/TreeFixtures.kt and kiteplot-network/test/fixtures/SankeyFixtures.kt
//
// Run it from the root of the repository, with a folder where `npm install d3-hierarchy d3-sankey` ran:
//   node tools/fixtures/layouts.mjs <folder>
// TreeFixtureTest and SankeyFixtureTest make the same data with the same random numbers.
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";

const folder = resolve(process.argv[2]) + "/";
const pkg = (name) => JSON.parse(readFileSync(folder + "node_modules/" + name + "/package.json", "utf8"));
const version = (name) => pkg(name).version;
const load = (name) => import("file://" + folder + "node_modules/" + name + "/" + pkg(name).main);
const { hierarchy, treemap, treemapSquarify, pack, partition } = await load("d3-hierarchy");
const { sankey } = await load("d3-sankey");

function numbers(seed) {
  let s = BigInt(seed);
  return () => {
    s = (s * 1103515245n + 12345n) % 2147483648n;
    return Number(s) / 2147483648;
  };
}

// Nine digits after the point are far finer than a pixel.
const text = (...v) => v.map((x) => String(Math.round(x * 1e9) / 1e9)).join(",");

function tree(k) {
  const next = numbers(k + 1);
  let id = 0;
  const node = (depth) => {
    const n = { name: "n" + id++, value: 0, children: [] };
    const count = depth === 0 ? 1 + Math.floor(next() * 12) : depth < 3 && next() < 0.5 ? 1 + Math.floor(next() * 6) : 0;
    // Some parents have a value of their own.
    if (count === 0 || next() < 0.2) n.value = next() * next() * 100 + 0.01;
    for (let i = 0; i < count; i++) n.children.push(node(depth + 1));
    return n;
  };
  return node(0);
}

const trees = [];
for (let k = 0; k < 20; k++) {
  const make = () => hierarchy(tree(k)).sum((d) => d.value).sort((a, b) => b.value - a.value);
  const write = (name, root, of) => trees.push(`${k} ${name} ${root.descendants().map((d) => d.data.name + ":" + of(d)).join(" ")}`);
  const box = (d) => text(d.x0, d.y0, d.x1, d.y1);
  write("treemap", treemap().tile(treemapSquarify).size([600, 400])(make()), box);
  write("padded", treemap().tile(treemapSquarify).size([600, 400]).paddingOuter(4)(make()), box);
  write("icicle", partition().size([1, make().height + 1])(make()), box);
  // Packing takes the radius from the value. A parent with a value of its own keeps the circle around its children.
  write("pack", pack().size([2, 2])(make()), (d) => text(d.x - 1, d.y - 1, d.r));
}

const flows = [];
for (let k = 0; k < 20; k++) {
  const next = numbers(k + 1);
  const stages = 2 + Math.floor(next() * 4);
  const sizes = Array.from({ length: stages }, () => 1 + Math.floor(next() * 6));
  const links = [];
  const names = [];
  const add = (from, to) => {
    const value = 1 + next() * 20;
    for (const n of [from, to]) if (!names.includes(n)) names.push(n);
    links.push({ source: names.indexOf(from), target: names.indexOf(to), value });
  };
  for (let s = 0; s + 1 < stages; s++) for (let a = 0; a < sizes[s]; a++) for (let b = 0; b < sizes[s + 1]; b++) if (next() < 0.6) add(`${s}.${a}`, `${s + 1}.${b}`);
  // A few links pass over a stage.
  for (let s = 0; s + 2 < stages; s++) if (next() < 0.5) add(`${s}.0`, `${s + 2}.0`);
  if (links.length === 0) continue;
  const g = sankey().size([600, 400]).nodeWidth(12).nodePadding(8)({ nodes: names.map((name) => ({ name })), links });
  flows.push(`${k} nodes ${g.nodes.map((n) => n.name + ":" + text(n.x0, n.y0, n.x1, n.y1)).join(" ")}`);
  flows.push(`${k} links ${g.links.map((l) => text(l.width, l.y0, l.y1)).join(" ")}`);
}

const head = "/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */\n\n";
// A string literal in Kotlin holds at most 65,535 bytes, so each layout is one.
const list = (rows) => "listOf(\n" + rows.map((r) => `    "${r}",\n`).join("") + ")\n";
mkdirSync("kiteplot-hierarchy/test/fixtures", { recursive: true });
mkdirSync("kiteplot-network/test/fixtures", { recursive: true });
writeFileSync("kiteplot-hierarchy/test/fixtures/TreeFixtures.kt", head + "package io.github.yuroyami.kiteplot.hierarchy.fixtures\n\n" +
  `/** From d3-hierarchy ${version("d3-hierarchy")}, written by tools/fixtures/layouts.mjs. Each line: tree, layout, then a name and a place for each node. */\n` +
  "internal val d3Trees: List<String> = " + list(trees));
writeFileSync("kiteplot-network/test/fixtures/SankeyFixtures.kt", head + "package io.github.yuroyami.kiteplot.network.fixtures\n\n" +
  `/** From d3-sankey ${version("d3-sankey")}, written by tools/fixtures/layouts.mjs. Each line: flow, then the box of each node, or the width and both ends of each link. */\n` +
  "internal val d3Flows: List<String> = " + list(flows));
