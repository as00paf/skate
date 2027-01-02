# Polish list

Small improvements nobody is working on (human, 2027-01-01). The human picks what matters; the lead then makes it a task (`issues reopen <ID>` for a line with an ID, `issues new` for the others). Real bugs and the human's requests never wait here: they are tasks.

The lead adds one line per idea, under its area. A line with an ID keeps its details in the tracker (`issues show <ID>`), where it is blocked as "polish list".

## Animation

- ANI-97: a slide or other move starts on the nearest foot, and the head turns more slowly. Today a toe can go 12 to 14 cm into the floor when he starts a slide on the wrong foot.
- ANI-108: a real dive clip for the Parkour Runner. He dives in his jump pose today.
- ANI-115: the skater leans with a steep ramp. His body stays upright today and his legs fold to one side.
- ANI-116: a place to attach objects on the upper chest. Backpack straps stand a few centimetres off the shoulders in a deep crouch.
- ANI-117: the front knee jumps by up to 15 cm in a frame at some starts of a slide.
- For a few frames of the running throw-down and step-off clips one leg is 1.5 to 3.7 cm too short to reach its place.
- A new kind of character that first appears in the middle of a game no longer stops it for 10 to 15 ms per clip (about 0.1 s the very first time), while its steps are fitted.
- Hands that hold a steering wheel a script turns follow it a frame late: up to 3.6 cm off for a moment in a quick turn (CrashBang!).
- After a bail on smooth flat ground the loose board can roll 15 m or more; it could slow down sooner. He can call it back.

## Gameplay

- GPL-174: footprints come exactly where the feet land, not every 0.7 m.
- GPL-175: the hands stay out of the wall in the first quarter second after he grabs an edge. They are up to 16 cm inside it today.
- Cars cost about 20 times more on the Jolt physics engine than on Bullet: 3.1 ms a step for four cars. It becomes a task if the race (SMP-96) misses 60 fps on Jolt.
- On Bullet, a ray that slips through a wide thin floor and hits something below it still reports the lower thing, and so does the kind that lists every hit (enemy sight, explosions). A ray that hits nothing at all was fixed in GPL-162.
- A character tint can colour more than one material: the red Rushers of the FPS arena keep a few small blue marks today.
- Standing still on a 20 degree slope, the Parkour Runner creeps down at about 5 cm/s.

## Assets and scripting

- AST-136: the editor, the CLI and the tests remove the files they unpack in the temp folder.
- AST-137: textures set to Compressed no longer hold up the main thread while they load.
- The Surface lists of materials and terrain layers show the name of a surface the project made, not a raw text key.
- SCR-97: compiled scripts are closed before their project folder is deleted, so nothing stays in the temp folder.
- A script that swaps an object's model for one already loaded shows it at once, and several parts change in the same frame. Today it shows a frame or more later, so CrashBang! keeps its hidden sled parts (it would save 180 of 879 objects and 0.2 to 0.3 ms a frame).
- Scripts can fill a UI Progress Bar; the loading screen example uses a slider today.

## Samples

- SMP-93: Big Island shows trees and a crate in the first view.
- SMP-98: Music and Effects volume rows in the Feature Showcase settings.
- Racing: the countdown number covers the car ahead, and one frame of 20 to 75 ms usually drops at GO.
- New projects list only English as an export language, so an exported game starts in English on a French PC until French is added by hand.
