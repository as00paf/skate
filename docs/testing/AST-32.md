# AST-32: pack index measured; JSON kept

Measurement and decision only: no behaviour changes, so there is nothing to test in the editor or the game and no
scene content. The results and the decision are in `docs/design/AST-18.md` §6. The atlas is under 0.6 % of a
start-up that is itself an underestimate, against a 5 % threshold, so the JSON atlas stays and protobuf is not
adopted.

Automated: `PackIndexStatsTest` (header-only read of a pack file, threshold, report format).
