// Evaluated once per script context. Turns the Kotlin ScriptContext into an idiomatic JS object.
globalThis.exports = {};
globalThis.module = { exports: globalThis.exports };

globalThis.__skateHandler = function (name) {
    const fn = globalThis.exports[name] !== undefined ? globalThis.exports[name] : globalThis[name];
    return typeof fn === 'function' ? fn : null;
};

globalThis.__skateWrap = function (c) {
    function rigidBody(b) {
        return {
            get mass() { return b.getMass(); },
            set mass(v) { b.setMass(v); },
            get linearVelocity() { return b.getLinearVelocity(); },
            set linearVelocity(v) { b.setLinearVelocity(v); },
            get angularVelocity() { return b.getAngularVelocity(); },
            set angularVelocity(v) { b.setAngularVelocity(v); },
            teleport: (position, rotation) => b.teleport(position, rotation === undefined ? null : rotation),
        };
    }

    // Prefab scatter item (SCR-18): detach() before moving or keeping it.
    function scatterItem(s) {
        return {
            get ruleId() { return s.getRuleId(); },
            get isRecording() { return s.isRecording(); },
            detach: () => s.detach(),
        };
    }

    // Seeded random (ECS-14): nextInt(until) or nextInt(from, until), nextFloat(), range(min, max), chance(p).
    function randomStream(r) {
        return {
            nextInt: (a, b) => (b === undefined ? r.nextInt(a) : r.nextInt(a, b)),
            nextFloat: () => r.nextFloat(),
            range: (min, max) => r.range(min, max),
            chance: (p) => r.chance(p),
        };
    }

    // The host entity behind a wrapped one, for scene.destroy; a local symbol, so scripts never meet it by name.
    const host = Symbol('entity');

    function entity(e) {
        const t = e.getTransform();
        return {
            [host]: e,
            get id() { return e.getId(); },
            get name() { return e.getName(); },
            set name(v) { e.setName(v); },
            transform: { position: t.getPosition(), rotation: t.getRotation(), scale: t.getScale() },
            getComponent(type) {
                const comp = e.component(type);
                if (comp === null || comp === undefined) return null;
                return type === 'RigidBody' ? rigidBody(comp) : type === 'ScatterItem' ? scatterItem(comp) : comp;
            },
            hasComponent(type) { return e.component(type) !== null; },
        };
    }

    const scene = c.getScene(), input = c.getInput(), physics = c.getPhysics();
    const events = c.getEvents(), time = c.getTime(), log = c.getLog(), random = c.getRandom();
    const props = c.getProperties(), state = c.getState(), saves = c.getSaves();

    return {
        entity: entity(c.getEntity()),
        scene: {
            find(name) { const e = scene.find(name); return e ? entity(e) : null; },
            findAll(name) { return Array.from(scene.findAll(name)).map(entity); },
            destroy(target) { return target && target[host] ? scene.destroy(target[host]) : false; },
        },
        input: {
            isKeyDown: (k) => input.isKeyDown(k),
            isKeyPressed: (k) => input.isKeyPressed(k),
            isKeyReleased: (k) => input.isKeyReleased(k),
            isMouseButtonDown: (b) => input.isMouseButtonDown(b),
            action: (n) => input.action(n),
            isActionDown: (n) => input.isActionDown(n),
            wasActionPressed: (n) => input.wasActionPressed(n),
            // Only an id: the project's priority and blocking for it (SCR-10).
            pushContext: (id, priority, blocking) => (priority === undefined && blocking === undefined)
                ? input.pushContext(String(id))
                : input.pushContext(id, priority === undefined ? 0 : priority, blocking === undefined ? 'consume' : blocking),
            popContext: (h) => input.popContext(h),
        },
        physics: {
            get gravity() { return physics.getGravity(); },
            raycast: (from, to) => { const d = physics.raycast(from, to); return d === null ? null : d; },
            raycastHit: (from, to) => {
                const h = physics.raycastHit(from, to);
                if (h === null || h === undefined) return null;
                const e = h.getEntity();
                return { entity: e ? entity(e) : null, point: h.getPoint(), normal: h.getNormal(), distance: h.getDistance() };
            },
            overlapBox: (center, halfExtents, yaw) =>
                Array.from(physics.overlapBox(center, halfExtents, yaw === undefined ? 0 : yaw)).map(entity),
        },
        events: {
            on: (name, handler) => events.on(name, (payload) => { handler(payload); }),
            emit: (name, payload) => events.emit(name, payload === undefined ? null : payload),
        },
        time: {
            get deltaTime() { return time.getDeltaTime(); },
            get fixedDeltaTime() { return time.getFixedDeltaTime(); },
            get elapsed() { return time.getElapsed(); },
        },
        log: {
            info: (m) => log.info(String(m)),
            warn: (m) => log.warn(String(m)),
            error: (m) => log.error(String(m)),
        },
        properties: props,
        state: {
            get: (k) => state.get(k),
            set: (k, v) => { state.put(k, v); },
        },
        random: {
            ...randomStream(random),
            get seed() { return Number(random.getSeed()); },
            stream: (name) => randomStream(random.stream(name)),
            reseed: (seed) => { random.reseed(seed); },
        },
        get reloadCount() { return c.getReloadCount(); },
        saves: {
            save: (slot) => saves.save(String(slot)),
            load: (slot) => saves.load(String(slot)),
            exists: (slot) => saves.exists(String(slot)),
            slots: () => Array.from(saves.slots()),
            delete: (slot) => saves.delete(String(slot)),
        },
    };
};
