-- ==============================================================================
-- Aperire Single-Statement High-Density Profiling Diagnostic
-- One-shot extraction of FrameTimeline, Input milestones, MainThread, RenderThread & DB
-- ==============================================================================

WITH
target_process AS (
  SELECT upid FROM process
  WHERE name LIKE '%aperire%'
     OR pid IN (SELECT pid FROM thread WHERE name LIKE '%aperire%' OR name = 'chestra.aperire')
  LIMIT 1
),
frametimeline_summary AS (
  SELECT
    '1_FRAME_TIMELINE' AS section,
    jank_type AS metric,
    cast(count(*) AS text) AS val_1,
    printf('avg: %.2fms', avg(dur / 1000000.0)) AS val_2,
    printf('max: %.2fms', max(dur / 1000000.0)) AS extra
  FROM actual_frame_timeline_slice
  WHERE upid = (SELECT upid FROM target_process)
  GROUP BY jank_type
),
input_events AS (
  SELECT
    '2_INPUT_EVENT' AS section,
    s.name AS metric,
    printf('dur: %.2fms', s.dur / 1000000.0) AS val_1,
    printf('ts: %d', s.ts) AS val_2,
    '' AS extra
  FROM slice s
  JOIN thread_track tt ON s.track_id = tt.id
  JOIN thread t ON tt.utid = t.utid
  WHERE t.is_main_thread = 1
    AND (s.name LIKE '%ACTION_DOWN%' OR s.name LIKE '%ACTION_UP%')
  ORDER BY s.ts DESC
  LIMIT 3
),
main_thread_top AS (
  SELECT
    '3_MAIN_THREAD_TOP' AS section,
    s.name AS metric,
    printf('dur: %.2fms', s.dur / 1000000.0) AS val_1,
    printf('ts: %d', s.ts) AS val_2,
    '' AS extra
  FROM slice s
  JOIN thread_track tt ON s.track_id = tt.id
  JOIN thread t ON tt.utid = t.utid
  WHERE t.is_main_thread = 1
    AND s.name NOT IN ('AndroidOwner:onTouch', 'ViewPostImeInputStage')
    AND s.name NOT LIKE 'deliverInputEvent%'
  ORDER BY s.dur DESC
  LIMIT 10
),
render_thread_top AS (
  SELECT
    '4_RENDER_THREAD_TOP' AS section,
    s.name AS metric,
    printf('dur: %.2fms', s.dur / 1000000.0) AS val_1,
    printf('ts: %d', s.ts) AS val_2,
    '' AS extra
  FROM slice s
  JOIN thread_track tt ON s.track_id = tt.id
  JOIN thread t ON tt.utid = t.utid
  WHERE t.name = 'RenderThread'
    AND s.name LIKE 'DrawFrames%'
  ORDER BY s.dur DESC
  LIMIT 5
),
contention_summary AS (
  SELECT
    '5_CONTENTION' AS section,
    substr(s.name, 1, 60) AS metric,
    printf('dur: %.2fms', s.dur / 1000000.0) AS val_1,
    coalesce(t.name, 'unknown') AS val_2,
    '' AS extra
  FROM slice s
  JOIN thread_track tt ON s.track_id = tt.id
  JOIN thread t ON tt.utid = t.utid
  WHERE s.name LIKE '%SQLiteConnectionPool%'
     OR s.name LIKE '%Lock contention%'
     OR s.name LIKE '%monitor contention%'
  ORDER BY s.dur DESC
  LIMIT 5
)
SELECT * FROM frametimeline_summary
UNION ALL
SELECT * FROM input_events
UNION ALL
SELECT * FROM main_thread_top
UNION ALL
SELECT * FROM render_thread_top
UNION ALL
SELECT * FROM contention_summary;
