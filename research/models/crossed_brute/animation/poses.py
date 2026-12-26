from brute_anim import P, mix
FR, FL = (1.3, -3.0, 0, 0, -22), (1.0, 3.0, 0, 0, 8)
# READY is the hub: every one-shot starts and ends here.
READY = P(hl=(0, .2, -1.3), hr=(8, -16, 0), sp=(8, 2, 0), ch=(8, 10, 0), hd=(2, 0, 0), jaw=4, br=-.4,
          aR=(8, 0, 24), fR=(-100, 0, 0), hR=(12, -10, 0), aL=(-28, 0, -24), fL=(-62, 0, 14), hL=(-10, 0, 0), FR=FR, FL=FL)
RELAX = P(hl=(-.3, 0, -.5), hr=(2, -5, 0), sp=(4, 0, 0), ch=(4, 3, 0), hd=(3, 0, 0), jaw=2, br=0,
          aR=(6, 0, 13), fR=(-26, 0, 0), hR=(14, 0, 0), aL=(4, 0, -13), fL=(-22, 0, 0), hL=(0, 0, 0), FR=(.7, -.6, 0, 0, -14), FL=(.6, .6, 0, 0, 10))
