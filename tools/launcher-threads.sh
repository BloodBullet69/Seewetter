p=$(pidof com.sec.android.app.launcher)
snap() { for t in /proc/$p/task/*; do s=$(cat $t/stat 2>/dev/null) || continue; n=${s#*\(}; n=${n%\)*}; r=${s##*\) }; set -- $r; echo "${t##*/} $(( ${12} + ${13} )) $n"; done; }
fr() { dumpsys gfxinfo $p | grep -m1 "Total frames rendered" | tr -dc 0-9; }
f0=$(fr); snap > /data/local/tmp/sw_a; sleep 8; snap > /data/local/tmp/sw_b; f1=$(fr)
echo "$1 frames=$((f1-f0)) $(awk 'NR==FNR{a[$1]=$2;next}{d=$2-a[$1]; if(d>0){t+=d; o=o" "$3"="d}}END{print "ticks="t+0 o}' /data/local/tmp/sw_a /data/local/tmp/sw_b) $(dumpsys power | grep -m1 mWakefulness= | tr -d ' ')"
rm /data/local/tmp/sw_a /data/local/tmp/sw_b
