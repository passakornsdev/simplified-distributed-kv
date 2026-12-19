# Failure Test Methodology

Start the schedule when the k6 test starts. Kill pods manually; the k6 script
does not perform failure injection.

| Elapsed minute | Action |
| --- | --- |
| 0, 1, 2, 3, 4 | Kill one pod at each minute. |
| 5 | No planned pod kill. |
| 6, 7, 8, 9 | Kill two randomly selected pods at each minute. |
