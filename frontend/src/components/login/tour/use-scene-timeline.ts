'use client'

import { useEffect, useState } from 'react'
import { animate, useReducedMotion } from 'motion/react'

/** Advances through phases 1..n at the given millisecond offsets. With reduced motion, jumps to the final phase. */
export function usePhase(schedule: readonly number[]) {
  const reduceMotion = useReducedMotion()
  const [phase, setPhase] = useState(0)

  useEffect(() => {
    if (reduceMotion) {
      setPhase(schedule.length)
      return
    }
    const timers = schedule.map((ms, i) => setTimeout(() => setPhase(i + 1), ms))
    return () => timers.forEach(clearTimeout)
  }, [reduceMotion, schedule])

  return phase
}

/** Counts from 0 to `max` once, one tick per interval. */
export function useTicker(max: number, intervalMs: number, startDelay = 0) {
  const reduceMotion = useReducedMotion()
  const [tick, setTick] = useState(0)

  useEffect(() => {
    if (reduceMotion) {
      setTick(max)
      return
    }
    let interval: ReturnType<typeof setInterval> | undefined
    const start = setTimeout(() => {
      interval = setInterval(() => {
        setTick((t) => {
          if (t + 1 >= max) clearInterval(interval)
          return Math.min(t + 1, max)
        })
      }, intervalMs)
    }, startDelay)
    return () => {
      clearTimeout(start)
      if (interval) clearInterval(interval)
    }
  }, [reduceMotion, max, intervalMs, startDelay])

  return tick
}

export function useCountUp(target: number, { duration = 1.2, delay = 0, decimals = 0 } = {}) {
  const reduceMotion = useReducedMotion()
  const [value, setValue] = useState(0)

  useEffect(() => {
    if (reduceMotion) {
      setValue(target)
      return
    }
    const controls = animate(0, target, { duration, delay, ease: [0.22, 1, 0.36, 1], onUpdate: setValue })
    return () => controls.stop()
  }, [reduceMotion, target, duration, delay])

  return value.toFixed(decimals)
}
