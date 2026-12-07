package fr.husi.bg

internal actual fun selectPlatformUpdateAsset(
    assets: List<UpdateAssetCandidate>,
    abis: List<String>,
): SelectedUpdateAsset? {
    val selected = selectApkAssetCandidates(assets, abis) ?: return null
    return SelectedUpdateAsset(asset = selected, blockmapUrl = selected.blockmapUrl)
}

internal actual fun currentInstalledBlockmapAssetName(): String? = null
