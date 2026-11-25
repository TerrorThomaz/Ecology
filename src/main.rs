mod boids;

use boids::{Boid, VIEW_RADIUS};
use macroquad::prelude::*;

const BOID_COUNT: usize = 200;

fn spawn(n: usize) -> Vec<Boid> {
    (0..n)
        .map(|_| {
            let angle = rand::gen_range(0.0, std::f32::consts::TAU);
            Boid {
                pos: vec2(rand::gen_range(0.0, screen_width()), rand::gen_range(0.0, screen_height())),
                vel: Vec2::from_angle(angle) * boids::MAX_SPEED * 0.5,
            }
        })
        .collect()
}

fn draw_boid(b: &Boid, color: Color) {
    let dir = b.vel.normalize_or(Vec2::X);
    let side = dir.perp();
    let tip = b.pos + dir * 8.0;
    let back = b.pos - dir * 4.0;
    draw_triangle(tip, back + side * 4.0, back - side * 4.0, color);
}

#[macroquad::main("Boids")]
async fn main() {
    rand::srand(miniquad::date::now() as u64);
    let mut flock = spawn(BOID_COUNT);
    let mut paused = false;

    loop {
        if is_key_pressed(KeyCode::Space) { paused = !paused; }
        if is_key_pressed(KeyCode::R) { flock = spawn(BOID_COUNT); }

        if !paused {
            // Clamp dt so dragging the window doesn't teleport everyone.
            boids::step(&mut flock, vec2(screen_width(), screen_height()), get_frame_time().min(0.05));
        }

        clear_background(Color::from_rgba(20, 24, 32, 255));
        for b in &flock[1..] { draw_boid(b, LIGHTGRAY); }
        // Boid 0 is highlighted with its view radius, to debug what one boid "sees".
        draw_circle_lines(flock[0].pos.x, flock[0].pos.y, VIEW_RADIUS, 1.0, DARKGREEN);
        draw_boid(&flock[0], ORANGE);

        draw_text(&format!("fps {}  |  space: pause  r: reset", get_fps()), 10.0, 20.0, 20.0, WHITE);
        next_frame().await
    }
}
