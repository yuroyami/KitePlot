#!/usr/bin/env python3
"""Writes kiteplot-bom, the POM that gives every KitePlot module the same version.

The Kotlin toolchain can not publish a BOM, so the release step uses this file.

  tools/bom.py write DIR      writes the POM into DIR, with the folders of a Maven repository
  tools/bom.py sign DIR       does the same, and adds the signature and the checksums. gpg must hold the key, and
                              KOTLIN_TOOLCHAIN_SIGNING_KEY_PASSPHRASE its password
  tools/bom.py check DIR      checks that DIR holds each artifact of the BOM and no other one, a KAR for each
                              multiplatform module, and a signature and checksums for each file
"""
import hashlib, os, pathlib, re, subprocess, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
TEMPLATE = (ROOT / 'library.module-template.yaml').read_text()
GROUP = re.search(r'^    group: (\S+)', TEMPLATE, re.M).group(1)
VERSION = re.search(r'^    version: (\S+)', TEMPLATE[TEMPLATE.index('  publishing:'):], re.M).group(1)
NAME = 'kiteplot-bom'
SIDE_FILES = ('.asc', '.md5', '.sha1')


def artifacts():
    """The artifacts of every module that applies the library template.

    The module itself holds the KAR with all JS, Wasm and native platforms. JVM and Android have their own artifacts.
    """
    out = []
    for module in re.findall(r'^  - (\S+)', (ROOT / 'project.yaml').read_text().split('plugins:')[0], re.M):
        file = ROOT / module / 'module.yaml'
        text = file.read_text() if file.exists() else ''
        if '//library.module-template.yaml' not in text:
            continue
        out.append(module)
        platforms = re.search(r'^  platforms:\s*\n((?:    - \S+\n)+)', text, re.M)
        if platforms:
            out += [f'{module}-{p}' for p in re.findall(r'- (\S+)', platforms.group(1)) if p in ('jvm', 'android')]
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


def sign(folder):
    file = write(folder)
    subprocess.run(['gpg', '--batch', '--yes', '--pinentry-mode', 'loopback', '--passphrase-fd', '0', '--armor', '--detach-sign', str(file)],
                   input=os.environ.get('KOTLIN_TOOLCHAIN_SIGNING_KEY_PASSPHRASE', '').encode() + b'\n', check=True)
    for algorithm in ('md5', 'sha1'):
        pathlib.Path(f'{file}.{algorithm}').write_text(hashlib.new(algorithm, file.read_bytes()).hexdigest())
    return file


def check(folder):
    base = pathlib.Path(folder) / GROUP.replace('.', '/')
    there = {p.parent.parent.name for p in base.glob(f'*/{VERSION}/*.pom')} - {NAME}
    listed = set(artifacts())
    problems = [f'in the BOM, but not built: {name}' for name in sorted(listed - there)]
    problems += [f'built, but not in the BOM: {name}' for name in sorted(there - listed)]
    for name in sorted(listed):
        if f'{name}-jvm' in listed and not (base / name / VERSION / f'{name}-{VERSION}.kar.xz').is_file():
            problems.append(f'no KAR: {name}')
    files = [p for p in pathlib.Path(folder).rglob('*') if p.is_file()]
    names = set(map(str, files))
    main = [n for n in sorted(names) if not n.endswith(SIDE_FILES + ('.sha256', '.sha512'))]
    problems += [f'no {side} file: {n}' for n in main for side in SIDE_FILES if n + side not in names]
    problems += [f'not version {VERSION}: {p}' for p in files if p.parent.name != VERSION]
    if not (base / NAME / VERSION / f'{NAME}-{VERSION}.pom').is_file():
        problems.append(f'no {NAME}')
    if problems:
        sys.exit('\n'.join(problems))
    print(f'{len(listed)} artifacts and the BOM, {len(main)} files, each with a signature and checksums')


if len(sys.argv) != 3 or sys.argv[1] not in ('write', 'sign', 'check'):
    sys.exit(__doc__)
{'write': lambda a: print(write(a)), 'sign': lambda a: print(sign(a)), 'check': check}[sys.argv[1]](sys.argv[2])
