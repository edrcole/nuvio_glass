# Nuvio One TV 1.2.0-beta.9.1 — Hotfix

A quick fix for making Nuvio One your Home screen on Google TV, and for the app closing by itself at startup.

## Fixes
- **Google TV:** the Home button switch turned itself off right away, so Nuvio One couldn't be your Home screen. Android blocks that switch for apps installed from a downloaded file. Your phone can now set it up for you, with no computer needed.
- The app could close by itself while starting.

**How to set it up:**
1. On the TV, open Settings > System > Developer options and turn on **USB debugging**. If there is **Wireless debugging**, turn that on too.
2. In Nuvio One, go to Settings > Launcher and turn on **Use Nuvio One as my Home screen**. If it's already on, open **Home button**.
3. Scan the QR code with your phone and follow the page. Choose **Allow** if the TV asks.

You can also do step 3 from the Nuvio One phone app, version 1.1.0-beta12.1 or newer: open the TV remote, then its options, and tap **Make Nuvio One the TV's Home**.

You can turn debugging off again afterwards.

**Alternative, without a phone:** choose **Do it without a phone** and turn on Display over other apps. With this way, you see the Nuvio One logo for a second before Home comes back.

## Improvements
- Debug reports now show how far a phone or watch got when connecting to the TV, to help find connection problems. They don't include codes, Wi-Fi names or full addresses.
- Removed an old button helper switch from the TV's Accessibility settings. It no longer did anything and could make the app crash.
