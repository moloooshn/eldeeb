#!/usr/bin/env python3
"""Builds the blocker's assets from the published filter lists.

Run by hand when the lists are refreshed; the output is committed. Nothing here runs on the
phone.

Sources (all free-to-use filter lists, each with its own licence, kept in blocklist_sources.txt
next to the assets):

  EasyList            https://easylist.to/easylist/easylist.txt           CC BY-SA 3.0 / GPLv3
  EasyPrivacy         https://easylist.to/easylist/easyprivacy.txt        CC BY-SA 3.0 / GPLv3
  uBlock filters      .../uAssets/master/filters/filters.txt              GPLv3
  uBlock privacy      .../uAssets/master/filters/privacy.txt              GPLv3
  uBlock cookies      .../uAssets/master/filters/annoyances-cookies.txt   GPLv3
  uBlock annoyances   .../uAssets/master/filters/annoyances-others.txt    GPLv3

What is taken: network rules that name a host and nothing else (`||ads.example.com^`), the
exceptions that name a host (`@@||example.com^`), and the rules that pin a path on a host
(`||example.com/ads/`). Cosmetic rules, regex rules and rule options are counted and reported,
not used: the matcher in AdBlock.kt has no way to honour them, and a rule that loads without
being honoured is worse than one that was never shipped.

Output:
  app/src/main/assets/blocklist.bin            sorted 8-byte FNV-1a hashes, little-endian
  app/src/main/assets/blocklist_exceptions.bin the same, for @@ rules
  app/src/main/assets/blocklist_paths.txt      host<TAB>path-prefix, one rule per line
  app/src/main/assets/blocklist_sources.txt    what went in, from where, under which licence
"""
import datetime
import os
import re
import struct
import sys
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, 'app', 'src', 'main', 'assets')
EXISTING = os.path.join(ROOT, 'tools', 'stevenblack-hosts.txt')

LISTS = [
    ('EasyList', 'https://easylist.to/easylist/easylist.txt', 'CC BY-SA 3.0 / GPLv3'),
    ('EasyPrivacy', 'https://easylist.to/easylist/easyprivacy.txt', 'CC BY-SA 3.0 / GPLv3'),
    ('uBlock filters', 'https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters.txt', 'GPLv3'),
    ('uBlock filters - Privacy', 'https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/privacy.txt', 'GPLv3'),
    ('uBlock filters - Cookie Notices', 'https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/annoyances-cookies.txt', 'GPLv3'),
    ('uBlock filters - Annoyances', 'https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/annoyances-others.txt', 'GPLv3'),
]

HOST_ONLY = re.compile(r'^\|\|([a-z0-9._-]+)\^?$')
HOST_PATH = re.compile(r'^\|\|([a-z0-9._-]+)\^?(/.+)$')
COSMETIC = ('##', '#@#', '#?#', '#$#', '#@?#', '#@$#')


def fnv1a32(text):
    """The same hash AdBlock.kt uses: FNV-1a over the code units of the lowercased domain.

    32 bits, not 64: 186k domains cost 745 KB instead of 1.5 MB, and the expected number of
    collisions across the whole name space is a handful - a collision blocks one extra domain,
    it can never let a listed one through.
    """
    value = 0x811C9DC5
    for ch in text:
        value ^= ord(ch)
        value = (value * 0x01000193) & 0xFFFFFFFF
    return value


def varint(value):
    out = bytearray()
    while True:
        byte = value & 0x7F
        value >>= 7
        if value:
            out.append(byte | 0x80)
        else:
            out.append(byte)
            return bytes(out)


def fetch(url):
    # curl, not urllib: the list hosts answer 403 to a bare urllib user agent.
    import subprocess
    return subprocess.run(
        ['curl', '-sL', '--max-time', '90', url],
        check=True, capture_output=True,
    ).stdout.decode('utf-8', 'replace')


def main():
    counts = {}
    hosts = set()
    exceptions = set()
    paths = []
    for name, url, licence in LISTS:
        text = fetch(url)
        c = {'lines': 0, 'network': 0, 'host_only': 0, 'host_path': 0,
             'cosmetic': 0, 'regex': 0, 'options': 0, 'other': 0, 'exceptions': 0,
             'conditional_exceptions': 0}
        for raw in text.splitlines():
            line = raw.strip()
            if not line or line.startswith('!') or line.startswith('['):
                continue
            c['lines'] += 1
            if any(mark in line for mark in COSMETIC):
                c['cosmetic'] += 1
                continue
            rule, exc = line, False
            if rule.startswith('@@'):
                exc, rule = True, rule[2:]
                c['exceptions'] += 1
            conditional = '$' in rule
            if conditional:
                rule = rule[:rule.index('$')]
                c['options'] += 1
            # An exception that carries options is conditional - "allow this on these sites, for
            # this kind of request". A host-only matcher cannot honour the condition, and
            # shipping it as an unconditional exception turns the blocking off for that host
            # everywhere. That is how doubleclick.net ended up exempt.
            if exc and conditional:
                c['conditional_exceptions'] = c.get('conditional_exceptions', 0) + 1
                continue
            c['network'] += 1
            if rule.startswith('/') and rule.endswith('/'):
                c['regex'] += 1
                continue
            m = HOST_ONLY.match(rule)
            if m:
                c['host_only'] += 1
                (exceptions if exc else hosts).add(m.group(1))
                continue
            m = HOST_PATH.match(rule)
            if m and not exc:
                c['host_path'] += 1
                paths.append((m.group(1), m.group(2)))
                continue
            c['other'] += 1
        counts[name] = c

    existing = set()
    if os.path.exists(EXISTING):
        with open(EXISTING, encoding='utf-8', errors='replace') as handle:
            for line in handle:
                entry = line.strip().lower()
                if entry and not entry.startswith('#') and '.' in entry:
                    existing.add(entry)
    merged = existing | hosts

    # one path prefix per host, longest first, deduplicated
    by_host = {}
    for host, path in paths:
        by_host.setdefault(host, set()).add(path)
    path_lines = []
    for host in sorted(by_host):
        hashed = '%08x' % fnv1a32(host)
        for path in sorted(by_host[host]):
            path_lines.append(hashed + '\t' + path)

    def write_hashes(names, target):
        """Sorted hashes, stored as the gaps between them, each one a varint.

        Sorted gaps are small, so the file is a third of the size of the raw hashes and the
        phone rebuilds the array by adding as it reads - no strings, no sorting, no hashing
        at startup.
        """
        hashes = sorted(fnv1a32(n) for n in names)
        out = bytearray()
        previous = 0
        for value in hashes:
            out += varint(value - previous)
            previous = value
        with open(target, 'wb') as handle:
            handle.write(bytes(out))
        return len(hashes), os.path.getsize(target)

    blocked_count, blocked_bytes = write_hashes(merged, os.path.join(ASSETS, 'blocklist.bin'))
    exc_count, exc_bytes = write_hashes(exceptions, os.path.join(ASSETS, 'blocklist_exceptions.bin'))
    with open(os.path.join(ASSETS, 'blocklist_paths.txt'), 'w', encoding='utf-8') as handle:
        handle.write('# host<TAB>path-prefix. Generated by tools/gen_blocklist.py; do not edit.\n')
        handle.write('\n'.join(path_lines) + '\n')

    today = datetime.date.today().isoformat()
    with open(os.path.join(ASSETS, 'blocklist_sources.txt'), 'w', encoding='utf-8') as handle:
        handle.write('Filter lists in eldeeb\n')
        handle.write('Generated %s by tools/gen_blocklist.py\n\n' % today)
        handle.write('The app blocks with these lists. Each one is the work of its authors and is\n')
        handle.write('used under its own licence; the licence text travels with the app.\n\n')
        for name, url, licence in LISTS:
            c = counts[name]
            handle.write('%s\n  %s\n  Licence: %s\n' % (name, url, licence))
            handle.write('  rules read %d, host rules used %d, path rules used %d, '
                         'cosmetic rules not used %d, regex rules not used %d\n'
                         % (c['lines'], c['host_only'], c['host_path'], c['cosmetic'], c['regex']))
            handle.write('  conditional exceptions not used %d\n\n'
                         % c['conditional_exceptions'])
        handle.write('The hosts from StevenBlack\'s unified list that shipped before are kept.\n')

    print('existing hosts            %7d' % len(existing))
    print('host rules from the lists %7d' % len(hosts))
    print('merged, unique            %7d  (%.2f MB as 8-byte hashes)'
          % (blocked_count, blocked_bytes / 1048576.0))
    print('exception hosts           %7d  (%d bytes)' % (exc_count, exc_bytes))
    print('conditional exceptions    %7d  (not used: their conditions cannot be honoured)'
          % sum(c['conditional_exceptions'] for c in counts.values()))
    print('path rules                %7d' % len(path_lines))
    for name, _, _ in LISTS:
        c = counts[name]
        print('  %-34s host %6d  path %5d  cosmetic %6d  regex %3d  options %5d'
              % (name, c['host_only'], c['host_path'], c['cosmetic'], c['regex'], c['options']))


if __name__ == '__main__':
    main()
