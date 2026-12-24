W="$1"; A="stake_survivor stake_villager stake_skull stake_sack stake_stacked effigy"; B="boots_waiting hanging_keepsakes place_setting taken_door pointer_cairn"
python contact.py "$W" c1.png 6 .3 $(for i in $A; do echo p_${i}_a.png; done) $(for i in $A; do echo p_${i}_b.png; done) &
python contact.py "$W" c2.png 5 .35 $(for i in $B; do echo p_${i}_a.png; done) $(for i in $B; do echo p_${i}_b.png; done) & wait
