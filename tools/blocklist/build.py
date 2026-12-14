#!/usr/bin/env python3
"""
Builds app/src/main/assets/safeweb/porn.bin from StevenBlack's "porn only" hosts file.

  python3 tools/blocklist/build.py <porn-hosts.txt> [out.bin]

The file holds a list of 64-bit FNV-1a hashes (signed, sorted ascending) of the blocked domains (see DomainFilter.kt for the reader).
A listed domain blocks itself and every subdomain, so entries that already have a listed parent are dropped.

Source: https://github.com/StevenBlack/hosts (MIT; the porn extension also credits two CC BY 4.0 lists, see THIRD_PARTY_NOTICES.md).
"""
import re, struct, sys, collections

MAGIC = b"SWBL"
VERSION = 1
FNV_OFFSET = 0xcbf29ce484222325
FNV_PRIME = 0x100000001b3

# Shared platforms that no adult list may take down as a whole. Individual subdomains stay blockable.
NEVER_BLOCK_WHOLE = {
    "blogspot.com", "wordpress.com", "tumblr.com", "github.io", "githubusercontent.com", "google.com", "youtube.com",
    "reddit.com", "twitter.com", "x.com", "facebook.com", "instagram.com", "wikipedia.org", "amazonaws.com", "cloudfront.net",
    "bing.com", "yahoo.com", "microsoft.com", "apple.com", "cloudflare.com", "netlify.app", "vercel.app", "weebly.com",
    "wixsite.com", "medium.com", "pinterest.com", "telegram.org", "t.me", "discord.com", "twitch.tv", "bit.ly",
}

def fnv1a64(s: str) -> int:
    """FNV-1a, as a SIGNED 64-bit number: the app searches the list as signed longs, so it must be sorted that way."""
    h = FNV_OFFSET
    for b in s.encode("ascii"):
        h ^= b
        h = (h * FNV_PRIME) & 0xFFFFFFFFFFFFFFFF
    return h - (1 << 64) if h >= (1 << 63) else h

def parse(path):
    names = set()
    for line in open(path, encoding="utf-8", errors="ignore"):
        line = line.split("#", 1)[0].strip()
        if not line:
            continue
        parts = line.split()
        if len(parts) < 2 or parts[0] not in ("0.0.0.0", "127.0.0.1"):
            continue
        for host in parts[1:]:
            host = host.strip(".").lower()
            if host in ("localhost", "localhost.localdomain", "local", "broadcasthost", "0.0.0.0", "ip6-localhost", "ip6-loopback"):
                continue
            if not re.fullmatch(r"[a-z0-9]([a-z0-9_-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9_-]*[a-z0-9])?)+", host):
                continue  # not a plain ASCII hostname with at least two labels (IDN appear as xn-- already)
            if len(host) > 253:
                continue
            names.add(host)
    return names

def collapse(names):
    out = set()
    for n in names:
        labels = n.split(".")
        # drop it when any parent (not the bare TLD) is listed
        if any(".".join(labels[i:]) in names for i in range(1, len(labels) - 1)):
            continue
        out.add(n)
    return out

def main():
    src = sys.argv[1]
    dst = sys.argv[2] if len(sys.argv) > 2 else "app/src/main/assets/safeweb/porn.bin"
    names = parse(src)
    dropped = {n for n in names if n in NEVER_BLOCK_WHOLE}
    names -= dropped
    collapsed = collapse(names)
    hashes = sorted({fnv1a64(n) for n in collapsed})
    collisions = len(collapsed) - len(hashes)
    with open(dst, "wb") as f:
        f.write(MAGIC + struct.pack(">II", VERSION, len(hashes)))
        for h in hashes:
            f.write(struct.pack(">q", h))
    print(f"parsed {len(names) + len(dropped)} names, dropped {len(dropped)} shared platforms, "
          f"{len(collapsed)} after collapsing subdomains, {len(hashes)} hashes ({collisions} collisions) -> {dst}")
    if dropped:
        print("dropped:", ", ".join(sorted(dropped)))
    tld = collections.Counter(n.rsplit(".", 1)[1] for n in collapsed)
    print("top TLDs:", tld.most_common(6))

if __name__ == "__main__":
    main()
