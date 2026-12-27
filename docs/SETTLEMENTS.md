# Settlements: three tiers

| Tier | Who | `Settlement` | Design |
| --- | --- | --- | --- |
| Lower | a band led by a Scattered or a Pack | `ENCAMPMENT` | `encampment_scattered` or `encampment_pack`, for a few days: [Encampments](ENCAMPMENT.md) |
| Middle | a band led by a Hunter, or by somebody Named without a crew | `BASE` | `raider_camp`, on a slope `hillside_hideout` |
| Upper | a Named crew (`PopulationGroup.crew`) | `STRONGHOLD` | `named_stronghold` from seven people on, `named_holdfast` below that |

The tier follows from who leads the group (`PopulationGroup.settlement()`) and is never saved. What a camp looks like is saved with the camp, so camps that already stand stay what they are, and whoever moves into a deserted one goes on being themselves.

## Side by side

![The three tiers](images/settlements/three_tiers.jpg)

| | Scattered | Pack | Base | Stronghold |
| --- | --- | --- | --- | --- |
| Blocks | 49 | 86 | 444 | 1170-1250, holdfast 1020-1050 |
| Protection | none | none | one fence, one gate, a tower | two walls, two gates, tower and lookouts |
| Stays | days | days | for good | for good |
| On guard by night, of nine | nobody posted | nobody posted | 1.2-1.8 | 2.6-3.8 |
| Somebody on guard, share of looks | - | - | 69-97 % | 100 % |
| A survivor walking up is noticed at | 15 blocks | 24 | 37 | 46 |
| Of the residents come | 2.5 of 4 | 3.7 of 8 | 2.7 of 8 | 6.8 of 8 |
| Damage in the 30 seconds after | 110 | 330 | 280 | 550 |

Guards: four nights each, a whole camp of nine. Walking up: six nights each, at walking pace towards the gate, stopping where somebody first noticed; averages, with much spread (base 26 to 48 blocks, 1 to 5 who came). The damage is what a survivor without armour would have taken, healed every tick; it compares the tiers and is no fight. The bands were mixed by hand: 4 Scattered; 3 Pack and 5 Scattered; 2 Hunters, 3 Pack and 3 Scattered; 5 Named, 2 Hunters and a Pack.

So a base notices sooner than a Pack out in the open, but fewer come out. Probably its walls also hide the survivor from those inside, and only a Named crew calls the others; that has not been examined.

## What a tier decides

`settlement/SettlementKind`, one class per tier:

- `settles`: whether a band of this size stays in one place.
- `home`: what they set out to build, from a seed. `whole`: everything it can have.
- `lean`: how much more or less than in the middle tier they feel like doing something. Multiplies `CampRoutine.weight`.

What a design decides itself (`StructureDefinition`):

- `reach`: how far out it goes, 13 unless it says otherwise. Finding a site, levelling, clearing, coming home and being at home all follow it. 22 is tested (`aSiteMayBeLargerThanTheFirstCamp`), 35 is the most.
- `hillside`: the design used on a slope, or null.
- `heap`: open ground where material lies before there are crates.

How to draw one: [Structures](STRUCTURES.md).

## Trying it

`/crossednomad camp spawn|build <size> [scattered|pack|base|stronghold]`. Without a kind it is a base, led by a Hunter (it was a Named crew before there were tiers).

## The upper tier

A yard within a yard, a gate with a screen behind it, a hall for whoever leads, and somebody who mostly keeps watch: [Stronghold](STRONGHOLD.md).
