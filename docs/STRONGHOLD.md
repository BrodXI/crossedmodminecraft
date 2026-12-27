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

- Somebody mostly keeps watch (`CampLife.post`): one in four of them, one more by night and while something is planned, and one time in four whoever is asked cannot be bothered. By night that is 2.9 to 3.0 of nine on the wall, on a lookout or walking around, with somebody there in 99 of 100 looks. A band led by a Hunter in `raider_camp` has 1.3 of nine there, and somebody in 81 of 100 (12 seeds each).
- More tormenting and worship, more quarrels, less strolling about (`StrongholdKind.lean`).
- Two walls are more than one path search gets through. Whoever goes in or out does it in stretches from gate to gate (`Blueprint.ways`). The way is walked by the traversal goal as always.
- Whoever is after somebody runs as they always did. Six of them, set down all around it, reached a survivor in the yard within 110 to 370 ticks and one in front of the gate within 180.
- The other way round, with the survivor behind the camp or beside it, all six got out and there in each of 57 layouts, the last of them after 140 to 450 ticks. Where the way over the wall is as long as the one through the gate, whoever is on one of them stays on it (`CampLife.holds`).
- From one yard into the other, or from outside, most places are farther than one path search goes, and a search that fails costs the most. So in a stronghold whoever looks for something to do skips what is too far through the gates, does not ask again for a while for what was not found, and all of them together fail at most twice in one look (`CampLife.found`). Whoever is outside goes to the gate first and sees from there.

One look at nine people by night, once a second, 12 seeds each after warming up, two servers beside each other:

| | Mean | 99th percentile | Longest | Highest mean of one seed |
| --- | --- | --- | --- | --- |
| `raider_camp`, a band | 0.16 ms | 1.6 ms | 10.4 ms | 0.54 ms |
| `named_holdfast` | 0.18 ms | 1.6 ms | 4.4 ms | 0.35 ms |
| `named_stronghold` | 0.16 ms | 1.5 ms | 3.1 ms | 0.19 ms |

The very first path search of a server takes 60 ms and more by itself, whatever camp it is in.

A walk is thrown away as a whole if one block of it is no place for a body, and whoever has one on the shortest way stands still. A candle on the floor, a chain at head height, a head on a stake, a ladder between two ends of a yard and a railing next to a bed have all done that. `whereverTheShortestWayGoesOneCanWalk` and `fromEverywhereThereIsAWayToTheNextGate` look for such places; draw nothing new without them. What stands on the ground is either nothing, or at least two blocks high, or a full block one can step on.

## When it stops being theirs

- **A crew that already has a camp keeps it.** What stands is saved with the camp and is not rebuilt.
- **They move on, or nobody is left.** Everything stays standing. The fire goes out, the lamps burn on, and their mark stays over the gate.
- **Somebody else finds it.** A band that settles and finds a deserted camp within 64 blocks takes it, whatever it is, as with every camp. They get the walls, the beds and the hall, and the hall belongs to whoever leads them. They do not get the watch or the temper: those follow who leads the band, not the building. Tested with a band led by a Hunter, a save and a reload included. Whatever was never finished they may finish.
- **A player** can break any of it and live there. What is broken stays broken; the others work around it.

## Limits

- A stronghold is never dug into a slope. Only a crew that has come down to `raider_camp` may hide in one.
- The wall has one way in. Whoever breaks through elsewhere has made a second one, and the crew does not close it.
- It has not been played yet; everything here is from tests, a soak and pictures of the client.
