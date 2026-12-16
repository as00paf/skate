package com.pafoid.skate.editor.commands.render

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessProfile

class SetPostProcessDefaultsCommand(config: PostProcessConfig, before: PostProcessProfile, after: PostProcessProfile) :
    SetValueCommand<PostProcessProfile>(before, after.clamped(), set = { config.projectDefaults = it })
