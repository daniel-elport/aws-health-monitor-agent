def cite: " [" + join(", ") + "]";

.report
| "\(.status) · \(.confidence) confidence\n\n\(.headline)\n\(.explanation)\(.explanationEvidence | cite)",
  (if .findings  != [] then "\nAlso:",       (.findings[]  | "- \(.claim)\(.evidence | cite)")  else empty end),
  (if .nextSteps != [] then "\nWhat to do:", (.nextSteps[] | "- \(.)")                          else empty end),
  (if .rejected  != [] then "\nLeft out:",   (.rejected[]  | "- \(.claim) (\(.reason))")        else empty end),
  "\nEvidence:", (.evidence | sort_by(.at)[] | "\(.id)\t\(.at[11:16])\t\(.summary)")
