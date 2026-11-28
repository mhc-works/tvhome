# Empfehlungen turn through the Apps' pool once a day

Home used to show each App's first titles in the App's own order, so an App that never changes its titles gave the same row every day. The row now turns each App's queue by a day count (whole days by the TV's clock, a new day starting at 4:00), so a different part of the pool is shown each day. The order in which the Apps take turns is shuffled by the same day count (`java.util.Random` seeded with the day), so no App sits on the same position every day. Same day, same row; no stored state.

This is an exception to "Home never chooses titles" (GLOSSARY.md, **Empfehlung**). It is hard to reverse, surprising, and a real trade-off between a fixed order and daily variety. We accept it because Home still rates nothing: the Apps supply every title, and Home only moves the window and the order of the Apps.

Decisions:
- Only an App whose queue is longer than the places it can fill is turned; a short queue stays as it is.
- The turn happens before hidden titles leave the queue, so hiding never moves the window; the refill comes from the same turned pool.
- The load still keeps a reserve of `RESERVE` titles after the turn, so a hide needs no reload (and pictures are checked only for those).
- No setting to switch it off; on for every TV, as this fork has one owner.
