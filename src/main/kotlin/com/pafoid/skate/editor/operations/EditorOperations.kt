package com.pafoid.skate.editor.operations

/**
 * Every operation, the single list the CLI (`skate ops`) and the MCP server (`tools/list`) are generated from. Each
 * area adds its own list here.
 */
object EditorOperations {
    val all: List<Operation<*>> = QueryOps.all + SaveOps.all + ProjectSettingsOps.all + InputSettingsOps.all +
        FractureOps.all + ProjectLifecycleOps.all + ProjectFileOps.all + ExportOps.all + SceneOps.all + EntityOps.all +
        ComponentOps.all + PrefabOps.all + MaterialOps.all + LookOps.all + TerrainOps.all + AnimationOps.all +
        AudioOps.all + PhysicsOps.all + ScriptOps.all + AssetOps.all + NavigationOps.all + ProjectAiFilesOps.all +
        OperationSearch.all + CaptureOps.all + PlayOps.all + CodeOps.all + ScenarioOps.all + OnlineOps.all +
        PlacementOps.all + AchievementOps.all + StatsOps.all + QuestOps.all + CurrencyOps.all + ShopOps.all +
        SkillOps.all + WeaponOps.all + ViewportOps.all + EditorAutomationOps.all + ImportCacheOps.all +
        ReplayOps.all + ReplaySettingsOps.all + ClothOps.all

    init {
        val duplicates = all.groupBy { it.id }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "Duplicate operation ids: $duplicates" }
    }

    fun find(id: String): Operation<*>? = all.firstOrNull { it.id == id }
}
