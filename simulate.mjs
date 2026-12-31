// Independent virtual-clock model. Does not execute Android or test Accessibility.
import assert from 'node:assert/strict'
let elapsed = 1000, wall = 1000000, boot = 1, session
const left = () => !session ? 0 : Math.max(0, Math.min(session.duration,
  boot === session.boot ? session.end - elapsed : session.wallEnd - wall))
function start(apps, duration) {
  if (!apps.length || left() || duration <= 0) return
  session = {apps, duration, boot, end:elapsed+duration, wallEnd:wall+duration}
}
const blocked = app => left()>0 && app!=='settings' && session.apps.includes(app)
function advance(ms){ elapsed+=ms; wall+=ms }
start([],300000)
assert.equal(left(),0)
start(['clock','video','settings'],300000)
assert(blocked('clock') && blocked('video') && !blocked('settings') && !blocked('maps'))
advance(120000)
start(['maps'],1000)
assert.equal(left(),180000)
wall+=3600000
assert(blocked('clock'))
wall-=3600000
advance(179999)
assert(blocked('clock'))
advance(1)
assert(!blocked('clock'))
start(['maps'],300000)
advance(90000)
boot++
elapsed=1000
assert.equal(left(),210000)
advance(210000)
assert(!blocked('maps'))
console.log('Five-minute model passed: immediate block, exemptions, no replacement, clock change, expiry, restart and reboot.')
