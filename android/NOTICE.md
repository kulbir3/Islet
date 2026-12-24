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
| `ui/SongPicker.kt`: adding songs to a playlist by picking from a list | `SongPickerBottomSheet.kt` |

Changes are marked at the top of each file. The Edit song screen keeps its changes inside Islet and does not
rewrite the audio file's tags.
