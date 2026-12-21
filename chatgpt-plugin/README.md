# ChatGPT plugin package

This folder is what gets uploaded to the OpenAI Platform to list Sheetsmith in ChatGPT.

- `plugin.json`: the listing (name, descriptions, links, icons) and the review test cases.
- `mcp.json`: the address of the running Sheetsmith server.
- `assets/`: the app icon in light and dark versions.

To build the ZIP, run this from inside this folder, so `plugin.json` sits at the top of the archive:

```bash
zip -r ../sheetsmith-plugin.zip plugin.json mcp.json assets
```

The demo video link is added in the dashboard before submitting. No passwords or keys belong in this folder.
