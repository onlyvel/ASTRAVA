# Supabase Backend

Supabase is reserved for online identity and shared ecosystem data. SQLite remains the local/offline store.

Planned components:
- Auth for user identity
- Postgres with Row Level Security for social and creator data
- Realtime for chat events and voice-session signaling
- Storage for community module packages and approved assets
- Edge Functions for privileged server-side operations

Security requirements:
- Never place the service-role key in the Android app or Rust client.
- Enable and test RLS for every user-facing table.
- Validate ownership and permissions server-side.
- Keep voice media transport separate from signaling; Realtime signaling alone is not a voice-media server.

No production schema or credentials are included yet.
