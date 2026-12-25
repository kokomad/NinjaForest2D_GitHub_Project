package com.khader.ninjaforest

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.media.AudioManager
import android.media.ToneGenerator
import kotlin.math.*
import kotlin.random.Random

class NinjaGameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var loop: Thread? = null
    @Volatile private var running = false
    @Volatile private var paused = false
    private val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 55)
    private var last = System.nanoTime()
    private var world = 0f
    private var playerX = 150f
    private var playerY = 0f
    private var vy = 0f
    private var grounded = true
    private var crouching = false
    private var health = 3
    private var coins = 0
    private var score = 0
    private var level = 1
    private var fireCooldown = 0f
    private var hurtCooldown = 0f
    private var gameOver = false
    private var levelBanner = 2.5f
    private var jumpHeld = false
    private var moveLeft = false
    private var moveRight = false
    private var fireHeld = false
    private var crouchHeld = false
    private val shots = mutableListOf<Projectile>()
    private val enemies = mutableListOf<Enemy>()
    private val treasures = mutableListOf<Treasure>()
    private val particles = mutableListOf<Particle>()
    private val trees = mutableListOf<Tree>()
    private val rng = Random(9)

    private data class Projectile(var x: Float, var y: Float, var vx: Float, var life: Float, val star: Boolean)
    private data class Enemy(var x: Float, var y: Float, var speed: Float, var hp: Int, val beast: Boolean, var phase: Float = 0f)
    private data class Treasure(var x: Float, var y: Float, var taken: Boolean = false)
    private data class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val color: Int)
    private data class Tree(var x: Float, var h: Float, var w: Float)

    init {
        holder.addCallback(this)
        isFocusable = true
        repeat(35) { trees.add(Tree(it * 230f + rng.nextInt(100), rng.nextInt(150, 300).toFloat(), rng.nextInt(65, 130).toFloat())) }
        populateWorld()
    }

    private fun populateWorld() {
        enemies.clear(); treasures.clear()
        val base = world + width.coerceAtLeast(800)
        repeat(8) { i ->
            val x = base + i * 420f + rng.nextInt(120, 280)
            enemies.add(Enemy(x, 0f, rng.nextInt(45, 90).toFloat(), if (rng.nextBoolean()) 1 else 2, i % 3 == 2))
            treasures.add(Treasure(x - 120, rng.nextInt(100, 210).toFloat()))
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) { resumeGame() }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) { pauseGame() }
    fun pauseGame() { paused = true; running = false; loop?.join(300) }
    fun resumeGame() {
        if (!holder.surface.isValid || running) return
        paused = false; running = true
        loop = Thread(this, "NinjaGameLoop").also { it.start() }
    }
    fun stopGame() { running = false; loop?.join(500); tone.release() }

    override fun run() {
        last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, .04f)
            last = now
            if (!paused) update(dt)
            val c = holder.lockCanvas()
            if (c != null) {
                try { drawGame(c) } finally { holder.unlockCanvasAndPost(c) }
            }
            try { Thread.sleep(8) } catch (_: InterruptedException) {}
        }
    }

    private fun update(dt: Float) {
        if (gameOver) return
        val w = width.toFloat(); val h = height.toFloat()
        val ground = h * .78f
        if (moveLeft) playerX -= 230f * dt
        if (moveRight || (!moveLeft && !crouchHeld)) playerX += 150f * dt
        playerX = playerX.coerceIn(70f, w * .48f)
        if (!grounded) { vy += 1250f * dt; playerY += vy * dt }
        if (playerY >= 0f) { playerY = 0f; vy = 0f; grounded = true }
        crouching = crouchHeld && grounded
        world += 190f * dt
        fireCooldown -= dt; hurtCooldown -= dt; levelBanner -= dt
        if (fireHeld && fireCooldown <= 0f) {
            shots.add(Projectile(playerX + 35, ground - 72 + playerY, 650f, 1.5f, true))
            fireCooldown = .32f
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 45)
        }
        shots.forEach { it.x += it.vx * dt; it.life -= dt }
        shots.removeAll { it.life <= 0 || it.x > world + w + 100 }
        enemies.forEach { e ->
            e.phase += dt * 4
            if (e.x - world < playerX + 60 && e.x - world > playerX - 120) e.x -= e.speed * dt * .4f
            if (e.x - world < playerX + 65 && e.x - world > playerX - 35 && hurtCooldown <= 0 && !crouching) {
                health--; hurtCooldown = 1.2f; tone.startTone(ToneGenerator.TONE_PROP_NACK, 120)
                burst(playerX, ground - 50, Color.RED)
                if (health <= 0) gameOver = true
            }
        }
        for (s in shots) for (e in enemies) {
            if (e.hp > 0 && abs(s.x - (e.x - world)) < 45 && abs(s.y - (ground - 45)) < 75) {
                e.hp = 0; s.life = 0f; score += if (e.beast) 150 else 100
                burst(s.x, s.y, Color.YELLOW)
            }
        }
        enemies.removeAll { it.hp <= 0 || it.x < world - 100 }
        treasures.forEach { t ->
            if (!t.taken && abs(t.x - world - playerX) < 48 && abs(t.y - (ground - 80 + playerY)) < 100) {
                t.taken = true; coins += 1; score += 25
                tone.startTone(ToneGenerator.TONE_PROP_ACK, 60)
                burst(playerX, ground - 90, Color.rgb(255, 205, 40))
            }
        }
        treasures.removeAll { it.taken || it.x < world - 100 }
        particles.forEach { p -> p.x += p.vx * dt; p.y += p.vy * dt; p.vy += 260 * dt; p.life -= dt }
        particles.removeAll { it.life <= 0 }
        if (enemies.size < 4 || treasures.size < 3) populateWorld()
        if (world > level * 4200f) { level++; levelBanner = 2.5f; health = min(3, health + 1); tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 180) }
    }

    private fun burst(x: Float, y: Float, color: Int) {
        repeat(12) {
            val a = rng.nextFloat() * 6.28f; val speed = rng.nextInt(70, 260).toFloat()
            particles.add(Particle(x, y, cos(a) * speed, sin(a) * speed, .45f + rng.nextFloat() * .4f, color))
        }
    }

    private fun drawGame(c: Canvas) {
        val w = c.width.toFloat(); val h = c.height.toFloat(); val ground = h * .78f
        val sky = LinearGradient(0f, 0f, 0f, h, Color.rgb(10, 25, 50), Color.rgb(30, 90, 76), Shader.TileMode.CLAMP)
        paint.shader = sky; c.drawRect(0f, 0f, w, h, paint); paint.shader = null
        // moon and distant mountains
        paint.color = Color.rgb(255, 230, 170); c.drawCircle(w * .82f, h * .17f, 34f, paint)
        paint.color = Color.rgb(20, 55, 60)
        val mountain = Path().apply { moveTo(0f, ground); for (i in 0..8) lineTo(i * w / 8, ground - (70 + (i % 3) * 45)); lineTo(w, ground); close() }
        c.drawPath(mountain, paint)
        trees.forEach { t ->
            val x = ((t.x - world * .45f) % (w + 250) + w + 250) % (w + 250) - 80
            paint.color = Color.rgb(55, 35, 28); c.drawRoundRect(x - 9, ground - t.h, x + 9, ground + 5, 8f, 8f, paint)
            paint.color = Color.rgb(13, 75, 55)
            c.drawOval(x - t.w, ground - t.h - 55, x + t.w, ground - t.h + 55, paint)
            paint.color = Color.rgb(22, 105, 68)
            c.drawOval(x - t.w * .7f, ground - t.h - 75, x + t.w * .65f, ground - t.h + 5, paint)
        }
        paint.color = Color.rgb(32, 48, 37); c.drawRect(0f, ground, w, h, paint)
        paint.color = Color.rgb(77, 115, 57); c.drawRect(0f, ground, w, ground + 12, paint)
        // vines and glowing fireflies
        repeat(16) { i ->
            val x = (i * 97f - world * .7f % w + w) % w
            paint.color = Color.argb(120, 110, 190, 120); c.drawLine(x, 0f, x + 15, 90f + (i % 4) * 18, paint)
            paint.color = Color.argb(170, 255, 230, 100); c.drawCircle(x + 20, ground - 130 - (i % 3) * 45, 2.5f, paint)
        }
        treasures.forEach { t -> if (!t.taken) {
            val x = t.x - world
            paint.color = Color.argb(80, 255, 205, 20); c.drawCircle(x, ground - t.y, 22f, paint)
            paint.color = Color.rgb(255, 190, 25); c.drawCircle(x, ground - t.y, 11f, paint)
            paint.color = Color.WHITE; c.drawCircle(x - 3, ground - t.y - 4, 3f, paint)
        } }
        enemies.forEach { e -> drawEnemy(c, e.x - world, ground, e) }
        shots.forEach { s ->
            paint.color = Color.argb(90, 255, 220, 80); c.drawCircle(s.x, s.y, 15f, paint)
            paint.color = Color.YELLOW; val star = Path()
            for (i in 0..9) { val a = i * Math.PI / 5; val r = if (i % 2 == 0) 13f else 5f
                val x = s.x + cos(a).toFloat() * r; val y = s.y + sin(a).toFloat() * r
                if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
            }; star.close(); c.drawPath(star, paint)
        }
        particles.forEach { p -> paint.color = p.color; paint.alpha = (255 * p.life).toInt().coerceIn(0,255); c.drawCircle(p.x, p.y, 3f + p.life * 4, paint) }; paint.alpha = 255
        drawNinja(c, playerX, ground + playerY)
        drawHud(c, w, h)
        if (levelBanner > 0) {
            paint.color = Color.argb(180, 0, 0, 0); c.drawRoundRect(w/2-120, 24f, w/2+120, 75f, 18f, 18f, paint)
            text(c, "LEVEL $level", w/2, 59f, 27f, Color.WHITE, true)
        }
        if (gameOver) {
            paint.color = Color.argb(210, 0, 0, 0); c.drawRect(0f,0f,w,h,paint)
            text(c, "MISSION FAILED", w/2, h/2-20, 38f, Color.WHITE, true)
            text(c, "Tap to restart", w/2, h/2+35, 23f, Color.YELLOW, true)
        }
    }

    private fun drawNinja(c: Canvas, x: Float, ground: Float) {
        val y = ground - if (crouching) 40f else 76f
        // shadow
        paint.color = Color.argb(90,0,0,0); c.drawOval(x-35, ground-5, x+35, ground+7, paint)
        // legs
        paint.color = Color.rgb(18, 20, 29)
        if (crouching) c.drawRoundRect(x-25,y+17,x+32,y+38,10f,10f,paint)
        else {
            c.drawRoundRect(x-18,y+30,x-3,y+65,7f,7f,paint)
            c.drawRoundRect(x+5,y+30,x+20,y+65,7f,7f,paint)
        }
        // body and arms
        paint.color = Color.rgb(28, 35, 48); c.drawRoundRect(x-22,y-5,x+22,y+40,12f,12f,paint)
        paint.color = Color.rgb(170, 25, 38); c.drawRect(x-23,y+2,x+22,y+9,paint)
        c.drawLine(x+5,y+8,x+38,y+23,paint)
        // head and mask
        paint.color = Color.rgb(20, 24, 35); c.drawCircle(x,y-22,23f,paint)
        paint.color = Color.rgb(190, 35, 45); c.drawRect(x-22,y-26,x+23,y-17,paint)
        paint.color = Color.WHITE; c.drawCircle(x+10,y-23,3f,paint)
        paint.color = Color.rgb(15,18,26); c.drawCircle(x+11,y-23,1.5f,paint)
        // scarf
        paint.color = Color.rgb(195, 28, 43)
        val scarf = Path().apply { moveTo(x-15,y-7); lineTo(x-52,y-17); lineTo(x-38,y+1); lineTo(x-17,y+3); close() }
        c.drawPath(scarf,paint)
    }

    private fun drawEnemy(c: Canvas, x: Float, ground: Float, e: Enemy) {
        val y = ground - 48f + sin(e.phase) * 3
        if (e.beast) {
            paint.color = Color.rgb(120, 75, 42); c.drawOval(x-35,y-28,x+35,y+25,paint)
            paint.color = Color.rgb(170, 115, 62); c.drawCircle(x+25,y-17,17f,paint)
            paint.color = Color.rgb(230, 70, 45); c.drawCircle(x+31,y-20,4f,paint)
            paint.color = Color.rgb(55, 35, 25); c.drawLine(x-15,y+15,x-20,y+35,paint); c.drawLine(x+16,y+15,x+20,y+35,paint)
        } else {
            paint.color = Color.rgb(80, 20, 30); c.drawRoundRect(x-22,y-28,x+22,y+30,8f,8f,paint)
            paint.color = Color.rgb(25, 25, 32); c.drawCircle(x,y-37,18f,paint)
            paint.color = Color.rgb(240, 195, 140); c.drawRect(x-15,y-40,x+17,y-32,paint)
            paint.color = Color.RED; c.drawCircle(x+8,y-36,3f,paint)
        }
    }

    private fun drawHud(c: Canvas, w: Float, h: Float) {
        paint.color = Color.argb(180, 5, 12, 22); c.drawRoundRect(18f,15f,280f,70f,18f,18f,paint)
        text(c, "♥ ".repeat(health.coerceAtLeast(0)), 35f, 52f, 24f, Color.rgb(255,80,90), false)
        text(c, "COINS $coins     SCORE $score", 305f, 49f, 20f, Color.WHITE, true)
        // touch controls
        button(c, 75f,h-75f, "◀", moveLeft); button(c, 175f,h-75f,"▶",moveRight)
        button(c, w-260f,h-75f,"▼",crouchHeld); button(c,w-160f,h-75f,"JUMP",jumpHeld); button(c,w-65f,h-75f,"★",fireHeld)
    }
    private fun button(c: Canvas,x:Float,y:Float,label:String,active:Boolean) {
        paint.color = if(active) Color.argb(210,180,65,40) else Color.argb(155,5,15,28)
        c.drawCircle(x,y,38f,paint)
        paint.style=Paint.Style.STROKE; paint.strokeWidth=2f; paint.color=Color.argb(210,220,230,240); c.drawCircle(x,y,38f,paint); paint.style=Paint.Style.FILL
        text(c,label,x,y+8, if(label=="JUMP") 15f else 25f,Color.WHITE,true)
    }
    private fun text(c:Canvas,s:String,x:Float,y:Float,size:Float,color:Int,bold:Boolean) {
        paint.color=color; paint.textSize=size; paint.typeface=if(bold) Typeface.create("sans-serif-condensed",Typeface.BOLD) else Typeface.DEFAULT
        paint.textAlign=Paint.Align.CENTER; c.drawText(s,x,y,paint); paint.textAlign=Paint.Align.LEFT
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x=event.x; val y=event.y; val w=width.toFloat(); val h=height.toFloat()
        if (gameOver && event.action==MotionEvent.ACTION_DOWN) { resetGame(); return true }
        if (event.action==MotionEvent.ACTION_UP || event.action==MotionEvent.ACTION_CANCEL) {
            moveLeft=false; moveRight=false; fireHeld=false; crouchHeld=false; jumpHeld=false
            return true
        }
        if (event.action==MotionEvent.ACTION_DOWN || event.action==MotionEvent.ACTION_MOVE) {
            if (y > h-130) {
                moveLeft=x<125; moveRight=x in 125f..225f
                crouchHeld=x in (w-305)..(w-215)
                if (x in (w-205)..(w-115) && event.action==MotionEvent.ACTION_DOWN && grounded) { vy=-560f; grounded=false; jumpHeld=true }
                fireHeld=x>w-110
            }
            return true
        }
        return true
    }

    private fun resetGame() {
        world=0f; playerX=150f; playerY=0f; vy=0f; health=3; coins=0; score=0; level=1
        shots.clear(); particles.clear(); gameOver=false; populateWorld()
    }
}
