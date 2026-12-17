export const MCP_PROFILES = ["public", "listener", "library", "creator"] as const;
export type McpProfile = (typeof MCP_PROFILES)[number];

const publicScopes = ["catalog:read", "lyrics:read_published", "community:read_public"] as const;
const listenerScopes = [...publicScopes, "recommendations:personalize", "library:read_self", "history:read_self", "playback:read_self", "profile:read_self", "assistant:messages_read"] as const;
const libraryScopes = [...listenerScopes, "library:write", "community:write", "playback:write_self"] as const;
const creatorScopes = [...libraryScopes, "creator:read_own", "creator:metadata_write", "creator:subtitle_submit"] as const;

export const PROFILE_SCOPES: Record<McpProfile, readonly string[]> = {
  public: publicScopes,
  listener: listenerScopes,
  library: libraryScopes,
  creator: creatorScopes
};

const explicitGrantScopes = ["recommendations:refresh", "assistant:history_delete"] as const;

export function readProfile(value: unknown): { present: boolean; profile: McpProfile | null } {
  if (value === undefined || value === null || value === "") return { present: false, profile: null };
  const raw = Array.isArray(value) ? value.length === 1 ? value[0] : "" : value;
  if (typeof raw !== "string" || !(MCP_PROFILES as readonly string[]).includes(raw)) return { present: true, profile: null };
  return { present: true, profile: raw as McpProfile };
}

export function scopesForProfile(profile: McpProfile, granted: readonly string[]): Set<string> {
  const visible = new Set<string>(PROFILE_SCOPES[profile]);
  if (profile === "library" || profile === "creator") {
    for (const scope of explicitGrantScopes) if (granted.includes(scope)) visible.add(scope);
  }
  return new Set(granted.filter(scope => visible.has(scope)));
}
