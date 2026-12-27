# The stronghold of a Named crew

What a crew that is somebody has made of a camp: the old yard with its fence in the middle, a later and higher wall around it, and between the two whatever they have needed since. Not a fort. Things stand where there was room, the wall is patched with other people's houses, and the ones on guard may well be bored.

![From the front](images/settlements/stronghold_front.jpg)
![From above](images/settlements/stronghold_above.jpg)
![The hall](images/settlements/stronghold_hall.jpg)
![Inside](images/settlements/stronghold_yard.jpg)
![By night](images/settlements/stronghold_night.jpg)

## Two sizes

| | Reach | For | If there is no room |
| --- | --- | --- | --- |
| `named_stronghold` | 19 | seven and more | `named_holdfast` |
| `named_holdfast` | 17 | five and six | `raider_camp` |

A place is looked for as for any camp. After every third refusal they make do with the next smaller design (`CampLife.makeDo`), so a crew in the hills is not left without a home. Measured on natural land, 30 random places of one world: `raider_camp` with its reach of 13 found a site at 20 of them, both strongholds at 18; the other ten were mostly sea. One search took up to 32 ms, against 15 for the reach of `raider_camp`.

Both are one design, `structure/design/NamedStronghold`, drawn from a seed out of `structure/StrongholdComponents`. The inner yard is at the back, in a corner or right beside the gate; corners are stepped; the wall may be cut in on one side; every building looks for a place of its own; and the crew has a trade that shows: butchers, jailers, preachers or wreckers. Only design and seed are saved.

## What is in it

- **The outer wall** (`RAMPART`), a block higher than the old fence, on stones, patched. The gate sticks out, three wide, with heads and the mark of this crew above it (`CampLife.sign`) and spikes and more heads in front. Behind it stands a screen, so nobody looks or shoots straight in.
- **The old fence** (`FENCE`) around the fire, with a gate of its own that does not line up with the outer one.
- **The hall** (`HALL`), a raised floor: the bed and the seat of whoever leads the owners, their mark, a board with plans. Nobody else lies or sits there.
- **A second house to sleep in** (`QUARTERS`), besides the old roof.
- **A tower** (`TOWER`), **a lookout** on the other side (`WATCH`) and places on the wall reached by steps.
- **What they do to people** (`TROPHIES`), or the cross, or both.

It is built in this order: ground, fire, old roof, crates, old fence, and only then hall, wall and the rest. Whatever is finished is lived in, so half of it looks like an ordinary camp that is being added to. Nine people with all the material need 16 400 to 19 300 ticks of work, about three times as long as for `raider_camp`. A crew sets out with one half of the late things and may add the others in time of plenty.

## How they live there

- Somebody mostly keeps watch (`CampLife.post`): one in four of them, one more by night and while something is planned, and one time in four whoever is asked cannot be bothered. By night that came to 2.3 to 3.5 of nine on the wall, on a lookout or walking around, with somebody there in 205 to 211 of 211 looks and seven to nine of them taking turns.
- More tormenting and worship, more quarrels, less strolling about (`StrongholdKind.lean`).
- Two walls are more than one path search gets through. Whoever goes in or out does it in stretches from gate to gate (`Blueprint.ways`). The way is walked by the traversal goal as always.
- Whoever is after somebody runs as they always did. Six of them, set down all around it, reached a survivor in the yard within 110 to 370 ticks and one in front of the gate within 180.
- A look at nine people costs about what it does in `raider_camp`: 189 to 312 against 334 microseconds, measured once a second in the test.

## When it stops being theirs

- **A crew that already has a camp keeps it.** What stands is saved with the camp and is not rebuilt.
- **They move on, or nobody is left.** Everything stays standing. The fire goes out, the lamps burn on, and their mark stays over the gate.
- **Somebody else finds it.** A band that settles and finds a deserted camp within 64 blocks takes it, whatever it is, as with every camp. They get the walls, the beds and the hall, and the hall belongs to whoever leads them. They do not get the watch or the temper: those follow who leads the band, not the building. Whatever was never finished they may finish.
- **A player** can break any of it and live there. What is broken stays broken; the others work around it.

## Limits

- A stronghold is never dug into a slope. Only a crew that has come down to `raider_camp` may hide in one.
- The wall has one way in. Whoever breaks through elsewhere has made a second one, and the crew does not close it.
- It has not been played yet; everything here is from tests, a soak and pictures of the client.
