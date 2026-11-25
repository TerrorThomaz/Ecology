// Pure simulation logic. No drawing in here — main.rs only reads `pos`/`vel`.
use macroquad::math::Vec2;

pub const VIEW_RADIUS: f32 = 50.0;
pub const MAX_SPEED: f32 = 120.0; // pixels per second
pub const SEPARATION_WEIGHT: f32 = 1.0;
pub const ALIGNMENT_WEIGHT: f32 = 1.0;
pub const COHESION_WEIGHT: f32 = 1.0;

#[derive(Clone, Copy, Debug)]
pub struct Boid {
    pub pos: Vec2,
    pub vel: Vec2,
}

// TODO(you): steer away from neighbours that are too close.
fn separation(_me: &Boid, _neighbours: &[&Boid]) -> Vec2 {
    Vec2::ZERO
}

// TODO(you): steer towards the average velocity of neighbours.
fn alignment(_me: &Boid, _neighbours: &[&Boid]) -> Vec2 {
    Vec2::ZERO
}

// TODO(you): steer towards the average position (centre of mass) of neighbours.
fn cohesion(_me: &Boid, _neighbours: &[&Boid]) -> Vec2 {
    Vec2::ZERO
}

/// Advance the whole flock by `dt` seconds inside a wrapping `size` world.
pub fn step(boids: &mut [Boid], size: Vec2, dt: f32) {
    // Phase 1: read-only — every boid decides based on the SAME snapshot.
    // ponytail: O(n²) neighbour scan, fine for a few hundred boids; use a spatial grid past ~2000.
    let accels: Vec<Vec2> = boids
        .iter()
        .map(|me| {
            let neighbours: Vec<&Boid> = boids
                .iter()
                .filter(|o| !std::ptr::eq(*o, me) && o.pos.distance(me.pos) < VIEW_RADIUS)
                .collect();
            separation(me, &neighbours) * SEPARATION_WEIGHT
                + alignment(me, &neighbours) * ALIGNMENT_WEIGHT
                + cohesion(me, &neighbours) * COHESION_WEIGHT
        })
        .collect();

    // Phase 2: write — apply the decisions.
    for (b, a) in boids.iter_mut().zip(accels) {
        b.vel = (b.vel + a * dt).clamp_length_max(MAX_SPEED);
        b.pos += b.vel * dt;
        b.pos.x = b.pos.x.rem_euclid(size.x);
        b.pos.y = b.pos.y.rem_euclid(size.y);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn moves_and_wraps() {
        let mut b = [Boid { pos: Vec2::new(99.0, 50.0), vel: Vec2::new(100.0, 0.0) }];
        step(&mut b, Vec2::new(100.0, 100.0), 0.1);
        assert!((b[0].pos.x - 9.0).abs() < 1e-3, "wrapped to {}", b[0].pos.x);
    }
}
