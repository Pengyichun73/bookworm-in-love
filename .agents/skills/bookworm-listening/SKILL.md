---
name: bookworm-listening
description: Use Bookworm MCP to answer public catalog, comment, recommendation, library, playback, profile, creator, and authorized AI-session questions with source-grounded results.
---

# Bookworm Listening

Use the connected Bookworm MCP server for source-grounded listening questions. Never invent a tool result, identifier, ranking, lyric line, comment, or personal preference.

## OAuth scopes

Always connect to the fixed endpoint `https://mcp.takagihub.online/mcp`. The server derives visible tools from the OAuth access token's actually granted scopes; do not add a `profile` query parameter or `X-Bookworm-Mcp-Profile` header. OAuth uses pre-registered static clients with exact allowlisted localhost callbacks and PKCE. Missing scopes must go through the project consent page.

- `catalog:read`, `lyrics:read_published`, and `community:read_public` expose public reads.
- `recommendations:personalize`, `library:read_self`, `history:read_self`, `playback:read_self`, `profile:read_self`, and `assistant:messages_read` expose the corresponding signed-in-user reads.
- Write and creator tools require their individual scopes and approval flow.

`recommendations:refresh`, AI-session deletion, metadata changes, and subtitle submission are never selected automatically.

## Choose the narrowest tool

- Use `bookworm_list_categories` when a category is unclear.
- Use `bookworm_suggest_catalog` for a short title hint, then search albums, tracks, or creators before using an identifier.
- Use `bookworm_get_public_album` and `bookworm_list_album_tracks` for one public album. Use category children only after a top-level category ID is known.
- Use `bookworm_get_public_ranking` for charts. State the category, dimension, and retrieval time. Never request purchase ranking.
- Use track, creator, and `bookworm_get_published_lyrics` only with verified IDs. Published lyrics are the only lyric source.
- Use comment tools only for opinions on a verified public track. Quote them as listener opinions, never as facts or official descriptions.
- For personal recommendations, list styles before a style request. Explain that results are algorithmic suggestions, not objective judgments.
- Use bookshelf, collection, subscription, listening, playback, profile, and AI-session tools only for the signed-in user.

Stable album, track, published-lyrics, and recent-track objects may also be read as MCP resources. Searches, pages, and writes stay tools.

## Authorization

- Missing or expired authorization must go through the project consent page. Never ask for a password, project JWT, OAuth token, or Cloudflare token.
- Do not supply `userId`; identity comes only from the verified OAuth token.
- Request only the scope needed. A missing scope is not permission to try another endpoint.
- The signed-in user can review or revoke a connection and individual scopes at `/mcp/connections`. Revocation takes effect on the next request.
- A write returns a preview and confirmation URL. Nothing changes until the signed-in user approves that exact preview. Do not bypass or repeat approval.
- Show the exact comment text before approval. Name the one object before deleting a comment or AI session.
- Recommendation refresh must show the current set that will be replaced.
- Subtitle submission requires an explicit statement that the user has the right to submit that text. It creates a pending revision and never publishes it.

## Boundaries

- Do not use MCP for balances, orders, payments, membership, VIP, purchases, refunds, pricing, approvals, uploads, publishing, playback control, database access, or operations.
- Do not upload media, approve or withdraw subtitles, or change publication, price, or visibility.
- Do not infer private content from an empty or unavailable result.
- Distinguish `ok`, `empty`, `unavailable`, insufficient scope, and service failure.
- Keep quoted lyrics and comments limited to the lines needed for the question.
