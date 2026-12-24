#!/usr/bin/env python3
"""Regenerate app/src/main/assets/blocklist.txt from StevenBlack/hosts (porn-only)."""
import pathlib
import re
import urllib.request

URL = "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn-only/hosts"
OUT = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/blocklist.txt"
# The app also blocks every subdomain of a listed name, so shared platforms must never be listed.
NEVER = set("""
google.com youtube.com facebook.com instagram.com whatsapp.com whatsapp.net wikipedia.org
twitter.com x.com t.co t.me telegram.org reddit.com tumblr.com blogspot.com wordpress.com
github.io github.com amazonaws.com cloudfront.net akamaized.net fastly.net netlify.app
vercel.app herokuapp.com weebly.com wixsite.com pages.dev workers.dev web.app firebaseapp.com
apple.com microsoft.com live.com yahoo.com bing.com duckduckgo.com pinterest.com snapchat.com
tiktok.com discord.com cloudflare.com co.uk com.au com.br co.jp com.vn
""".split())
NAME = re.compile(r"^(?=.{4,253}$)([a-z0-9_-]{1,63}\.)+[a-z0-9-]{2,63}$")

text = urllib.request.urlopen(URL).read().decode("utf-8", "replace")
names = set()
for line in text.splitlines():
    parts = line.split("#")[0].split()
    if len(parts) == 2 and parts[0] == "0.0.0.0":
        name = parts[1].lower().rstrip(".")
        name = name[4:] if name.startswith("www.") else name
        if NAME.match(name) and not name.replace(".", "").isdigit():
            names.add(name)
print("dropped shared platforms:", sorted(names & NEVER))
names -= NEVER


def has_listed_parent(name):
    labels = name.split(".")
    return any(".".join(labels[i:]) in names for i in range(1, len(labels) - 1))


final = sorted(n for n in names if not has_listed_parent(n))
OUT.write_text("\n".join(final) + "\n")
print(len(final), "domains ->", OUT)
