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
(`||example.com/ads/`).

Rule options are honoured, not thrown away. A rule that carries `$script`, `$image`,
`$subdocument`, `$xmlhttprequest` and the rest of the request types, or `$third-party` /
`$first-party`, is shipped with that condition attached: the phone asks the matcher what kind
of request it is looking at, and the rule fires only for that kind. A rule that needs something
the matcher cannot know - a `domain=` scope, a `$popup`, a `$redirect`, a `$csp`, a
`$removeparam`, a `$header` - is skipped and counted, because shipping it stripped bare blocks
a whole host where the list meant one narrow thing, and an ad blocker that breaks pages gets
switched off. Cosmetic rules and regex rules are still counted and reported, not used.

Output:
  app/src/main/assets/blocklist.bin            sorted 8-byte FNV-1a hashes, little-endian
  app/src/main/assets/blocklist_exceptions.bin the same, for @@ rules
  app/src/main/assets/blocklist_cond.bin       conditional host rules: hash gaps, then a 3-byte
                                               mask per rule (request type x first/third party)
  app/src/main/assets/blocklist_paths.txt      host<TAB>path-prefix<TAB>mask, one rule per line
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

# The request types the matcher can name, in the order AdBlock.kt numbers them. The bit of a
# conditional rule is (type << 1) | party, so the two sides of the phone must agree on this
# table: a type added here without a line in AdBlock.kt would shift every rule by one bit.
TYPE_INDEX = {
    'other': 0,
    'script': 1,
    'image': 2,
    'stylesheet': 3, 'css': 3,
    'subdocument': 4, 'frame': 4,
    'xmlhttprequest': 5, 'xhr': 5,
    'media': 6,
    'font': 7,
    'websocket': 8,
    'ping': 9, 'beacon': 9,
    'document': 10, 'doc': 10,
    'object': 11, 'object-subrequest': 11,
}
ALL_TYPES = set(range(12))

# Options a host matcher cannot honour. A rule carrying one of these is skipped whole rather
# than shipped stripped: `$domain=` would block the host on every site instead of the ones the
# list named, `$popup` would block the host's images because it once served a popup, and
# `$redirect` would block where the list meant to substitute a harmless stub.
UNSUPPORTED_OPTIONS = {
    'domain', 'denyallow', 'to', 'from', 'redirect', 'redirect-rule', 'csp', 'removeparam',
    'replace', 'urlskip', 'method', 'header', 'popup', 'important', 'match-case', 'badfilter',
    'generichide', 'ghide', 'specifichide', 'shide', 'elemhide', 'ehide', 'webrtc', 'all',
    'inline-script', 'inline-font', 'empty', 'mp4', 'status', 'reason', 'permissions',
    'strict1p', 'strict3p', 'ipaddress', 'genericblock', 'inline-speculation-rules',
}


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


def read_options(options):
    """What a rule's `$...` tail asks for, in the two dimensions the matcher has.

    Returns (types, parties, refused). `refused` names the first option that cannot be
    honoured; the caller skips the rule and counts why. types and parties are sets:
    {0} is first-party, {1} third-party, {0, 1} both.
    """
    types = set(ALL_TYPES)
    parties = {0, 1}
    seen_type = False
    seen_party = False
    negated = []
    for raw in options.split(','):
        opt = raw.strip().lower()
        if not opt:
            continue
        if opt in ('third-party', '3p'):
            seen_party = True
            parties &= {1}
            continue
        if opt in ('~third-party', 'first-party', '1p'):
            seen_party = True
            parties &= {0}
            continue
        name = opt[1:] if opt.startswith('~') else opt
        if name in TYPE_INDEX:
            index = TYPE_INDEX[name]
            if opt.startswith('~'):
                negated.append(index)
            else:
                if not seen_type:
                    types = set()
                    seen_type = True
                types.add(index)
            continue
        if name in UNSUPPORTED_OPTIONS:
            return None, None, name
        # An option nobody has taught this script about is refused, not guessed at: a rule
        # that fires for the wrong kind of request is the over-blocking this whole change
        # exists to stop.
        return None, None, 'unknown:' + name
    for index in negated:
        types.discard(index)
    if not seen_type:
        types = set(ALL_TYPES)
        for index in negated:
            types.discard(index)
    if not types:
        return None, None, 'no-type-left'
    return types, parties, None


def mask_for(types, parties):
    mask = 0
    for index in types:
        for party in parties:
            mask |= 1 << (index * 2 + party)
    return mask


def main():
    counts = {}
    hosts = set()
    exceptions = set()
    paths = []
    cond_hosts = {}
    refused = {}
    for name, url, licence in LISTS:
        text = fetch(url)
        c = {'lines': 0, 'network': 0, 'host_only': 0, 'host_path': 0,
             'cosmetic': 0, 'regex': 0, 'options': 0, 'other': 0, 'exceptions': 0,
             'conditional_exceptions': 0, 'cond_used': 0, 'cond_refused': 0}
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
            types = parties = None
            if conditional:
                options = rule[rule.index('$') + 1:]
                rule = rule[:rule.index('$')]
                c['options'] += 1
                types, parties, why = read_options(options)
            # An exception that carries options is conditional too - "allow this on these
            # sites, for this kind of request". The exception table has no mask, so it is
            # dropped rather than shipped unconditional: dropping an exception keeps a block,
            # which is the safe direction, while shipping it bare turns blocking off for that
            # host everywhere.
            if exc and conditional:
                c['conditional_exceptions'] += 1
                continue
            if conditional and types is None:
                c['cond_refused'] += 1
                refused[why] = refused.get(why, 0) + 1
                continue
            c['network'] += 1
            if rule.startswith('/') and rule.endswith('/'):
                c['regex'] += 1
                continue
            mask = 0 if not conditional else mask_for(types, parties)
            m = HOST_ONLY.match(rule)
            if m:
                if conditional:
                    c['cond_used'] += 1
                    cond_hosts[m.group(1)] = cond_hosts.get(m.group(1), 0) | mask
                else:
                    c['host_only'] += 1
                    (exceptions if exc else hosts).add(m.group(1))
                continue
            m = HOST_PATH.match(rule)
            if m and not exc:
                c['host_path'] += 1
                paths.append((m.group(1), m.group(2), mask))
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

    # one path prefix per host, longest first, deduplicated. A path can be pinned by both a
    # bare rule and a conditional one, so the masks of the same path are or-ed together.
    by_host = {}
    for host, path, mask in paths:
        by_host.setdefault(host, {}).setdefault(path, 0)
        by_host[host][path] |= mask
    path_lines = []
    for host in sorted(by_host):
        hashed = '%08x' % fnv1a32(host)
        for path in sorted(by_host[host]):
            mask = by_host[host][path]
            # The mask column is written only when there is a condition to carry: 6,843 rules
            # at a wasted column each is 25 KB in the APK for nothing.
            if mask:
                path_lines.append(hashed + '\t' + path + '\t' + ('%06x' % mask))
            else:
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

    def write_cond(target):
        """Conditional host rules: the same gap-encoded hash list, then one 3-byte mask each.

        The masks live after the hashes rather than beside them so the hash section is exactly
        the format the other two tables use, and the reader finds the boundary by counting the
        varints it just decoded.
        """
        ordered = sorted((fnv1a32(n), m) for n, m in cond_hosts.items())
        gaps = bytearray()
        masks = bytearray()
        previous = 0
        for value, mask in ordered:
            gaps += varint(value - previous)
            previous = value
            masks += struct.pack('<I', mask)[:3]
        with open(target, 'wb') as handle:
            handle.write(bytes(gaps))
            handle.write(bytes(masks))
        return len(ordered), os.path.getsize(target)

    blocked_count, blocked_bytes = write_hashes(merged, os.path.join(ASSETS, 'blocklist.bin'))
    exc_count, exc_bytes = write_hashes(exceptions, os.path.join(ASSETS, 'blocklist_exceptions.bin'))
    cond_count, cond_bytes = write_cond(os.path.join(ASSETS, 'blocklist_cond.bin'))
    with open(os.path.join(ASSETS, 'blocklist_paths.txt'), 'w', encoding='utf-8') as handle:
        handle.write('# host<TAB>path-prefix<TAB>mask. Generated by tools/gen_blocklist.py; do not edit.\n')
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
            handle.write('  conditional host rules honoured %d, conditional rules refused %d\n'
                         % (c['cond_used'], c['cond_refused']))
            handle.write('  conditional exceptions not used %d\n\n'
                         % c['conditional_exceptions'])
        handle.write('The hosts from StevenBlack\'s unified list that shipped before are kept.\n')

    print('existing hosts            %7d' % len(existing))
    print('host rules from the lists %7d' % len(hosts))
    print('merged, unique            %7d  (%.2f MB as 8-byte hashes)'
          % (blocked_count, blocked_bytes / 1048576.0))
    print('exception hosts           %7d  (%d bytes)' % (exc_count, exc_bytes))
    print('conditional host rules    %7d  (%d bytes, %.1f KB)'
          % (cond_count, cond_bytes, cond_bytes / 1024.0))
    print('conditional exceptions    %7d  (not used: their conditions cannot be honoured)'
          % sum(c['conditional_exceptions'] for c in counts.values()))
    print('conditional rules refused %7d' % sum(refused.values()))
    for why, count in sorted(refused.items(), key=lambda kv: -kv[1])[:12]:
        print('    %-28s %6d' % (why, count))
    print('path rules                %7d' % len(path_lines))
    for name, _, _ in LISTS:
        c = counts[name]
        print('  %-34s host %6d  path %5d  cosmetic %6d  regex %3d  options %5d  '
              'cond used %5d  refused %5d'
              % (name, c['host_only'], c['host_path'], c['cosmetic'], c['regex'], c['options'],
                 c['cond_used'], c['cond_refused']))


if __name__ == '__main__':
    main()
