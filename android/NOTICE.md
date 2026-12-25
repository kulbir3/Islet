# Code adapted from PixelPlay

Parts of the Android app are adapted from [PixelPlay](https://github.com/theovilardo/PixelPlay) by theovilardo,
which is licensed under the **GNU General Public License v3.0 or later**. The text of the license is in
[`LICENSE`](LICENSE). Because of that, the Android app is distributed under the same license, and its source
stays available in this repository.

What was adapted, and where:

| Islet | From PixelPlay |
| --- | --- |
| `ui/SongSheet.kt`: the song options sheet (layout, Options and Info tabs, delete, "set as sound") | `SongInfoBottomSheet.kt`, `SongInfoBottomSheetViewModel.kt` |
| `youtube/AudioMeta.kt`: codec, bitrate and sample rate of a file | `utils/AudioMetaUtils.kt` |
| `ui/SongEditor.kt`: the Edit song screen's layout and fields | `EditSongSheet` and its fields |
| `MultiLangRomanizer.kt`, `OnDemandIpadicTokenizer.kt`: lyrics pronunciation for Korean, Hindi, Punjabi, Cyrillic, Chinese and Japanese | `utils/LyricsUtils.kt` (MultiLangRomanizer), `utils/OnDemandIpadicTokenizer.kt` |
| `youtube/EmbeddedLyrics.kt`: lyrics written inside a song file, or in a .lrc file beside it | `utils/EmbeddedLyricsInspector.kt`, `LyricsRepositoryImpl.findLocalLyricsFile` |
| `ui/SongPicker.kt`: adding songs to a playlist by picking from a list | `SongPickerBottomSheet.kt` |

Changes are marked at the top of each file. The Edit song screen keeps its changes inside Islet and does not
rewrite the audio file's tags.
