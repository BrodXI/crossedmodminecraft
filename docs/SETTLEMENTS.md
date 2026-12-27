# Settlements: three tiers

| Tier | Who | `Settlement` | Design |
| --- | --- | --- | --- |
| Lower | a band led by a Scattered or a Pack | `ENCAMPMENT` | `encampment_scattered` or `encampment_pack`, for a few days: [Encampments](ENCAMPMENT.md) |
| Middle | a band led by a Hunter, or by somebody Named without a crew | `BASE` | `raider_camp`, on a slope `hillside_hideout` |
| Upper | a Named crew (`PopulationGroup.crew`) | `STRONGHOLD` | `named_stronghold` from seven people on, `named_holdfast` below that |

The tier follows from who leads the group (`PopulationGroup.settlement()`) and is never saved. What a camp looks like is saved with the camp, so camps that already stand stay what they are, and whoever moves into a deserted one goes on being themselves.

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
