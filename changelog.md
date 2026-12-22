## 🔧 Changes

- The interface picks its font by the language of the game
- Opening the interface or closing the game no longer counts pending counters twice
- Keep the selected time range, chart type and selection when reopening the interface, and reset
  the world-scoped state when another world is joined
- Queries of a previous world, player, category, range or source are dropped when the selection
  changes
- Draw and export only when the chart matches the current selection, range, granularity and chart
  type
- The range controls stay visible when the range has no data, with a hint of where the newest data
  is
- Sparse series are drawn with point markers, so a single bucket is visible in line and area charts
- Time axis ticks stay inside the range and are labelled by the bucket granularity (no more
  `00:00:00` for a month bucket)
- Hour buckets are aligned to the local time zone, including the offsets that are not a whole hour
- Multi-object charts show the source in their legend and summary, and the summary no longer lists
  an empty source for the counters without one
- Export files get a unique name instead of overwriting an earlier export of the same name
- The image export positions bars and candles by time instead of by data index
- Escape returns to the pause menu in the versions where the interface was closed straight to the
  game (1.8.9–1.12.2, 1.14.4–1.17.1, 26.1 and 26.2)

## 🐛 Fixes

- Player deaths are recorded on every version
- Item pickups count only what is actually picked up (pickup delay, owner and full inventory are
  respected, partial pickups count the moved amount)
- Crafting result takes are recorded as crafted, and items dropped with the drop key are recorded on
  every version
- Tools are recorded by their actual durability change instead of the requested amount
- Taking an item out of a crafting grid is no longer counted as a container acquisition
- Item drops (and every counter without a source) are found again by the source filter and the
  summary
- Fishing is counted once, not once more when the caught item is picked up
- Entity names of the legacy versions fall back safely instead of failing or showing `null`
