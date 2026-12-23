# Boids: Behavioural Model Outline

Craig Reynolds, *"Flocks, Herds, and Schools: A Distributed Behavioral Model"* (SIGGRAPH 1987).

The central idea is that a flock has **no leader and no global plan**. Each boid follows a few local
rules using only what it can see nearby. The flocking you see on screen comes out of those
local rules (emergence).

## 1. The agent

Each boid has:
- `pos`: position
- `vel`: velocity (direction × speed)
- a perception area: neighbours within `VIEW_RADIUS` (optionally only within a field-of-view angle)

Each tick:
1. Find the neighbours.
2. Each rule returns a steering vector.
3. Combine them with weights: `accel = w_s·sep + w_a·ali + w_c·coh`.
4. `vel += accel · dt`, then clamp to `MAX_SPEED`.
5. `pos += vel · dt`.

**Snapshot rule:** every boid decides using the *same* state of the world, and only then does
everyone move. If boids update in place one by one, boid 0 moves first and boid 1 reacts to where
boid 0 *will* be, which skews the results. `step()` handles this in two phases.

## 2. The three rules

| Rule | Intent | Sketch |
|---|---|---|
| **Separation** | Avoid crowding / collisions | for each neighbour: `away = me.pos - n.pos`, weight by `1/distance` (closer means a stronger push), sum them |
| **Alignment** | Match heading with neighbours | `avg(n.vel) - me.vel` |
| **Cohesion** | Stay with the group | `avg(n.pos) - me.pos` |

Each rule should return `Vec2::ZERO` when there are no neighbours, because averaging over 0 is a division by zero.

### Steering formula (Reynolds, 1999 refinement)
`steer = desired_velocity - current_velocity`, clamped to a `MAX_FORCE`.
The clamp gives boids momentum, so they turn gradually and don't snap.

## 3. Tuning knobs and what they do

| Knob | Too low | Too high |
|---|---|---|
| Separation weight | boids collapse into a single point | the flock scatters like a gas |
| Alignment weight | a chaotic swarm | rigid "marching" in a straight line |
| Cohesion weight | the flock splits and drifts apart | it clumps into a tight ball |
| View radius | many tiny groups | one giant blob |
| Max force | sluggish, drifting turns | jittery, twitchy motion |

Separation often uses a *smaller* radius than alignment and cohesion.

## 4. Extensions (towards the Minecraft-mob goal)

- **Field of view**: ignore neighbours behind you (`dot(dir, to_neighbour) > cos(fov/2)`).
- **Obstacle avoidance**: steer away from walls and terrain instead of wrapping around the edges.
- **Goal seeking**: herds drift towards grass or water. Add a weighted "seek target" rule.
- **Predator / flee**: a strong separation-like force from predators with a large radius, giving panic and stampedes.
- **Leader / herd animals**: some boids weight cohesion towards the parent; others wander.
- **Ground-bound herding**: for land mobs, keep it 2D (x/z) and add random wander, slower speeds and grazing pauses.
- **Individual variation**: per-boid weights, so not every sheep behaves the same (the "mobs too generic" complaint).

## 5. Performance notes

- The naive neighbour search is O(n²). That's fine up to around 1–2k boids.
- After that, use a uniform spatial grid with cell size = view radius, so each boid checks only 9 cells.
- Compare squared distances (`distance_squared`) to avoid `sqrt`.

## 6. Iteration plan

1. [ ] Cohesion only: boids should clump.
2. [ ] Add separation: the clumps should get breathing room.
3. [ ] Add alignment: real flocking.
4. [ ] Add `MAX_FORCE` steering clamp.
5. [ ] Field of view.
6. [ ] Live tuning keys or sliders for the weights.
7. [ ] Obstacles / predators.

## References

- Reynolds 1987, *Flocks, Herds, and Schools*
- Reynolds 1999, *Steering Behaviors For Autonomous Characters*
- Reynolds' boids page: https://www.red3d.com/cwr/boids/
