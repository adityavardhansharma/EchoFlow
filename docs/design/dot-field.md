# The dot field

How the chat shows that EchoFlow is working. One set of dots, rearranged for each kind of work.

| State | Arrangement | Used for |
| --- | --- | --- |
| Wait | resting disc | sent, nothing back yet |
| Think | turning sphere | reasoning, reading results |
| Search | outgoing ripples | web search |
| Tool | scanned grid | loading an on-device model |
| Delegate | three clusters | Adviser, Fusion, Echo Agents |
| Recall | inward spiral | reading or saving a memory |
| Write | travelling wave | the answer arriving |

Rules:

1. **The arrangement carries the meaning.** Colour never does, so it works in every theme.
2. **The mesh means live.** Only `DotOrb` has a glow. Finished work never does.
3. **No container.** Work sits on the chat surface: an orb and two lines while live, one line after.
4. **One moving thing per piece of work.** Rows inside a step use still `DotMark`s.
5. **Finished work is quiet.** It settles to one neutral line and opens on tap. Errors stay open.
6. **Words say it too.** The orb is decorative; the title beside it names the state.

Pieces: `DotField` (positions, no Compose), `DotOrb` (live), `DotMark` (settled), `DotDisclosure`
(the row both share) and `ActivityTrail` (reasoning and searches). With animations turned off, each
state is a still arrangement. Drawing is plain Canvas because custom shaders need Android 13.
