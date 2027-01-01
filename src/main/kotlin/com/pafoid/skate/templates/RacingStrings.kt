package com.pafoid.skate.templates

internal val RACING_STRINGS: Map<String, TemplateText> = mapOf(
    "racing.lap" to TemplateText("Lap  %s / %s", "Tour  %s / %s"),
    "racing.time" to TemplateText("Time  %s", "Temps  %s"),
    "racing.last" to TemplateText("Last lap  %s", "Dernier tour  %s"),
    "racing.best" to TemplateText("Best lap  %s", "Meilleur tour  %s"),
    "racing.speed" to TemplateText("%s km/h", "%s km/h"),
    "racing.place" to TemplateText("Position  %s / %s", "Position  %s / %s"),
    "racing.row" to TemplateText("%s   %s", "%s   %s"),
    "racing.row.time" to TemplateText("%s", "%s"),
    "racing.count" to TemplateText("%s", "%s"),
    "racing.go" to TemplateText("GO!", "PARTEZ !"),
    "racing.ready" to TemplateText(
        "Drive through the start line to start the clock",
        "Franchissez la ligne de départ pour lancer le chrono",
    ),
    "racing.grid" to TemplateText("Three laps: be the first to finish", "Trois tours : soyez le premier à finir"),
    "racing.next" to TemplateText("Next: the yellow gate", "Prochaine porte : la jaune"),
    "racing.finished" to TemplateText(
        "Finished in %s!  Best lap %s", "Terminé en %s !  Meilleur tour %s",
    ),
    "racing.won" to TemplateText("You won in %s!", "Vous avez gagné en %s !"),
    "racing.lost" to TemplateText("You finished %s of %s", "Vous finissez %s sur %s"),
    "racing.again" to TemplateText(
        "{action:${RacingTemplate.RESET_ACTION}}  again      " +
            "{action:${RacingTemplate.MODE_ACTION}}  time trial or race",
        "{action:${RacingTemplate.RESET_ACTION}}  recommencer      " +
            "{action:${RacingTemplate.MODE_ACTION}}  contre la montre ou course",
    ),
    "racing.choice" to TemplateText("Time trial or race?", "Contre la montre ou course ?"),
    "racing.choice.trial" to TemplateText("Time trial", "Contre la montre"),
    "racing.choice.race" to TemplateText("Race against %s cars", "Course contre %s voitures"),
    "racing.car.you" to TemplateText("You", "Vous"),
) + RacingRival.entries.associate { it.nameKey to TemplateText(it.en, it.fr) }
