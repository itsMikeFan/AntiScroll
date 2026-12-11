#!/usr/bin/env python3
"""Strip personal data from an Inspector dump before it goes into rules/golden (the repo is public).

Keeps structure, IDs, classes, bounds and state. Keeps a content description or text only when it is
a generic Instagram or TikTok label; usernames, captions, message previews and counts are dropped.

    python3 tools/redact_dump.py IN.json rules/golden/com.instagram.android/HOME_FEED__device-x.json
"""
import json, re, sys

KEEP = {
    "Home", "Reels", "Profile", "Search and explore", "Search", "Grid view", "Photos of you", "Create",
    "Create New", "Create a reel", "Notifications", "Comment", "Like", "Share", "Save", "Add to Saved",
    "More", "more", "Options", "More options", "Edit profile", "Share profile", "Add to story", "Repost",
    "Reposted", "New Message", "Friends", "General", "Requests", "See more", "Tune", "reels tray container",
    "Professional dashboard entry point", "Suggested for you", "More actions for this post",
    "Open camera to send  a photo or video message", "New, create highlight", "Your profile. No story",
    "Camera", "Gallery", "Voice message, press and hold to record", "Open emoji reaction sheet",
    # TikTok: bottom bar, feed tabs, Inbox rows, video actions.
    "Inbox", "Shop", "For You", "Following", "Explore", "LIVE", "Activity", "New followers",
    "System notifications", "Messages", "Favorites", "Favourites", "Send", "Back", "Add",
}
# Generic labels with a count or a name inside: keep the label, drop the variable part.
PATTERNS = [
    (re.compile(r"^(Message|All|Primary)(, \d+ unread messages?)?$"), lambda m: m.group(1)),
    (re.compile(r"^Reel by .+?\. (Double tap to play or pause\.)$"), lambda m: "Reel by user. " + m.group(1)),
]

def desc(d):
    if d in KEEP:
        return d
    for p, f in PATTERNS:
        m = p.match(d)
        if m:
            return f(m)
    return None

def clean(n):
    for key in ("desc", "text"):
        if n.get(key) is not None:
            d = desc(n[key])
            if d is None:
                del n[key]
            else:
                n[key] = d
    for c in n.get("children", []):
        clean(c)
    return n

if __name__ == "__main__":
    src, dst = sys.argv[1:3]
    dump = json.load(open(src, encoding="utf-8"))
    clean(dump["root"])
    with open(dst, "w", encoding="utf-8") as f:
        json.dump(dump, f, ensure_ascii=False, separators=(",", ":"))
