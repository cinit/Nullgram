# Local volume only: upstream merge notes

**Preserve this rule when resolving conflicts:** while **Local volume only** is
on, changing another participant's volume, muting them, or unmuting them must
affect only this device. None of those actions may send or queue a
`phone.editGroupCallParticipant` request. The user's own microphone controls
must still work.

Upstream Android sends a participant edit when the slider is released, even
for a regular member. With `manage_call` rights, that edit can change the
[default volume for other listeners](https://core.telegram.org/api/group-calls).
Dragging to zero can mute the speaker for the group. Nullgram keeps the
upstream controls available when the user explicitly turns local volume off.

## State and lifetime

[VoIPService.java](../../TMessagesProj/src/main/java/org/telegram/messenger/voip/VoIPService.java) owns a
[GroupCallVolume.java](../../TMessagesProj/src/main/java/org/telegram/messenger/voip/GroupCallVolume.java) instance for the current call.
The feature defaults to **on** for members and admins in active chat-bound
voice chats. Private calls, standalone conferences, and RTMP streams keep
their upstream behavior.

- The switch and overrides live in memory. Reopening the call sheet or
  reconnecting within the same session keeps them. Leaving and rejoining
  starts a fresh session with local volume enabled.
- `toggleLocalVolume` replaces the session and reapplies the server values.
  `setGroupCallPeer` also drops overrides when switching the join identity,
  but preserves the switch setting. Old popups compare session references
  so a delayed gesture cannot cross a mode or identity change.
- Overrides use signed peer IDs. Participant objects can be replaced and
  audio stream IDs (SSRCs) can change. A peer can have both microphone and
  screen-share audio. Apply the same gain to both.
- A local mute retains the previous gain. Unmuting restores that gain or
  follows the latest cached server value if there was no override. **Reset
  volume** clears both the mute and the override. An explicit 100% is still
  an override, so resetting must not write `10000`.

## Conflict points

### Participant controls and outgoing requests

In [GroupCallActivity.java](../../TMessagesProj/src/main/java/org/telegram/ui/GroupCallActivity.java), keep the local branch of
`VolumeSlider.onSeekBarDrag` **before** upstream writes to `volume`,
`volume_by_admin` or `flags`. Preview through `setParticipantVolume`, save
on release and restore the previous mix on cancellation. A local change must
leave the cached Telegram participant intact.

In `showMenuForCell`, preserve `LOCAL_TOGGLE_MUTE` and `LOCAL_RESET`.
Upstream's "Mute for me" also sends an RPC. The zero-volume path goes
through `processSelectedOption`, and unmuting can send both `muted=false`
and `volume=10000`. Keep all three paths out of local mode. If upstream
adds menu IDs, resolve collisions in both menu creation and dispatch.
Keep unrelated moderation actions and the user's own controls.

In `VoIPService.editCallMember`, retain the `GroupCallVolume.blocksEdit`
guard before request construction. It checks field presence, including
`false` and `0`. The account user represents the local microphone even
when Telegram later maps that user to `groupCallPeer` for a channel identity.
If upstream moves request construction, carry the guard to the new send path.

### Incoming updates and playback

Keep upstream's participant and version handling in
[ChatObject.java](../../TMessagesProj/src/main/java/org/telegram/messenger/ChatObject.java). The fork applies the local mix **after**
the merge. `volume_by_admin` affects incoming cache updates. It cannot
disable outgoing edits.

- `Call.processParticipantsUpdate` calls `reapplyLocalVolume` on the merged
  participant so overrides reach replacement streams. Leave peers without
  overrides on the upstream update path.
- `Call.setParticiapantsVolume` (upstream spelling) matches the active call
  by object identity after a list reload. Restoring the old negated chat ID
  comparison can skip this refresh.
- In `VoIPService`, both `setParticipantsVolume` and
  `broadcastUnknownParticipants` must resolve gain through `getPlaybackVolume`.
  The latter writes directly to the native engine when it discovers a source.
  A fix limited to the slider will lose the override on this path.

The effective volume is zero for `muted_by_you` or a local mute, then the
local override if present, otherwise `ChatObject.getParticipantVolume`.
Keep Telegram's speaking restrictions in force. The existing native
`setVolume` takes the gain divided by `10000.0`. This feature needs no
changes to the TL schema, JNI, tgcalls, or WebRTC.

### UI and supporting files

- `GroupCallActivity` owns the top-right menu switch and the gray hint.
  Keep the hint as a sibling between `volumeLayout` and `buttonsLayout`
  so neither padded background grows. Only overlap the menu shadows when
  there is no hint. When the switch is off, the hint distinguishes a personal
  Telegram edit from a change that may affect other listeners. Permissions
  affect the warning and moderation actions, not access to the switch.
- [GroupCallUserCell.java](../../TMessagesProj/src/main/java/org/telegram/ui/Cells/GroupCallUserCell.java) displays the effective volume
  and mute. [GroupCallStatusIcon.java](../../TMessagesProj/src/main/java/org/telegram/ui/Components/voip/GroupCallStatusIcon.java) mirrors mute on
  video tiles. [GroupCallRenderersContainer.java](../../TMessagesProj/src/main/java/org/telegram/ui/Components/voip/GroupCallRenderersContainer.java) and
  `GroupCallActivity` skip locally muted speakers in speaking notifications
  and automatic speaker selection. Keep these reads consistent with
  `VoIPService.isMutedForMe`.
- Keep the five `VoipLocalVolume`, `VoipLocalVolumeHint`,
  `VoipSyncedVolumeHint`, `VoipAdminVolumeHint` and `VoipResetVolume` entries
  in the [English](../../TMessagesProj/src/main/res/values/strings_nullgram.xml),
  [Simplified Chinese](../../TMessagesProj/src/main/res/values-zh/strings_nullgram.xml)
  and [Traditional Chinese](../../TMessagesProj/src/main/res/values-zh-rTW/strings_nullgram.xml)
  resources when merging translation updates.
- [GroupCallVolumeTest.java](../../TMessagesProj/src/test/java/org/telegram/messenger/voip/GroupCallVolumeTest.java) covers the session state
  and edit guard. [TMessagesProj/build.gradle.kts](../../TMessagesProj/build.gradle.kts)
  declares JUnit 4 for the test source set only.
