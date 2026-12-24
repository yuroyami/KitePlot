#!/usr/bin/env python3
"""Writes kiteplot-bom, the POM that gives every KitePlot module the same version.

The Kotlin toolchain can not publish a BOM, so the release step uses this file.

  tools/bom.py write DIR            writes the POM into DIR, with the folders of a Maven repository
  tools/bom.py check REPOSITORY     checks that each artifact of the BOM is in a local Maven repository, and no other one
  tools/bom.py bundle FILE.zip      writes the signed POM as a bundle for Maven Central. gpg must hold the key, and
                                    SIGNING_KEY_PASSWORD its password
"""
import hashlib, os, pathlib, re, subprocess, sys, tempfile, zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
TEMPLATE = (ROOT / 'library.module-template.yaml').read_text()
GROUP = re.search(r'^    group: (\S+)', TEMPLATE, re.M).group(1)
VERSION = re.search(r'^    version: (\S+)', TEMPLATE[TEMPLATE.index('  publishing:'):], re.M).group(1)
NAME = 'kiteplot-bom'
SUFFIX = {'wasmJs': 'wasm-js', 'wasmWasi': 'wasm-wasi'}


def artifacts():
    """The artifacts of every module that applies the library template: the module, and one for each platform."""
    out = []
    for module in re.findall(r'^  - (\S+)', (ROOT / 'project.yaml').read_text().split('plugins:')[0], re.M):
        file = ROOT / module / 'module.yaml'
        text = file.read_text() if file.exists() else ''
        if '//library.module-template.yaml' not in text:
            continue
        out.append(module)
        platforms = re.search(r'^  platforms:\s*\n((?:    - \S+\n)+)', text, re.M)
        if platforms:
            out += [f'{module}-{SUFFIX.get(p, p.lower())}' for p in re.findall(r'- (\S+)', platforms.group(1))]
        elif not re.search(r'^product: jvm/lib$', text, re.M):
            sys.exit(f'{file}: the list of platforms has a form that this script does not know')
    return out


def pom():
    rows = ''.join(
        f'      <dependency>\n        <groupId>{GROUP}</groupId>\n        <artifactId>{a}</artifactId>\n'
        f'        <version>{VERSION}</version>\n      </dependency>\n' for a in artifacts())
    return f'''<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
  <modelVersion>4.0.0</modelVersion>
  <groupId>{GROUP}</groupId>
  <artifactId>{NAME}</artifactId>
  <version>{VERSION}</version>
  <packaging>pom</packaging>
  <name>KitePlot BOM</name>
  <description>The versions of all KitePlot modules, so an app names one version.</description>
  <url>https://github.com/yuroyami/KitePlot</url>
  <licenses>
    <license>
      <name>The Apache License, Version 2.0</name>
      <url>https://www.apache.org/licenses/LICENSE-2.0.txt</url>
    </license>
  </licenses>
  <developers>
    <developer>
      <id>yuroyami</id>
      <name>yuroyami</name>
      <url>https://github.com/yuroyami</url>
    </developer>
  </developers>
  <scm>
    <url>https://github.com/yuroyami/KitePlot</url>
    <connection>scm:git:git://github.com/yuroyami/KitePlot.git</connection>
    <developerConnection>scm:git:ssh://git@github.com/yuroyami/KitePlot.git</developerConnection>
  </scm>
  <dependencyManagement>
    <dependencies>
{rows}    </dependencies>
  </dependencyManagement>
</project>
'''


def write(folder):
    file = pathlib.Path(folder) / GROUP.replace('.', '/') / NAME / VERSION / f'{NAME}-{VERSION}.pom'
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(pom())
    return file


def check(repository):
    base = pathlib.Path(repository) / GROUP.replace('.', '/')
    there = {p.parent.parent.name for p in base.glob(f'kiteplot-*/{VERSION}/*.pom')} - {NAME}
    listed = set(artifacts())
    for name in sorted(listed - there):
        print(f'in the BOM, but not published: {name}')
    for name in sorted(there - listed):
        print(f'published, but not in the BOM: {name}')
    if listed != there:
        sys.exit(1)
    print(f'the BOM lists all {len(listed)} artifacts')


def bundle(target):
    with tempfile.TemporaryDirectory() as folder:
        file = write(folder)
        subprocess.run(['gpg', '--batch', '--yes', '--pinentry-mode', 'loopback', '--passphrase-fd', '0', '--armor', '--detach-sign', str(file)],
                       input=os.environ.get('SIGNING_KEY_PASSWORD', '').encode() + b'\n', check=True)
        for algorithm in ('md5', 'sha1', 'sha256', 'sha512'):
            pathlib.Path(f'{file}.{algorithm}').write_text(hashlib.new(algorithm, file.read_bytes()).hexdigest())
        with zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED) as out:
            for part in sorted(file.parent.iterdir()):
                out.write(part, part.relative_to(folder))


if len(sys.argv) != 3 or sys.argv[1] not in ('write', 'check', 'bundle'):
    sys.exit(__doc__)
{'write': lambda a: print(write(a)), 'check': check, 'bundle': bundle}[sys.argv[1]](sys.argv[2])
