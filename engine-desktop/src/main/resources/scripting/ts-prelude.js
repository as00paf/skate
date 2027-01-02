// Evaluated once per script context. Turns the Kotlin ScriptContext into an idiomatic JS object.
globalThis.exports = {};
globalThis.module = { exports: globalThis.exports };

globalThis.__skateHandler = function (name) {
    const fn = globalThis.exports[name] !== undefined ? globalThis.exports[name] : globalThis[name];
    return typeof fn === 'function' ? fn : null;
};

// Helpers shared by the entity script wrapper (__skateWrap) and project scripts (__skateHooks).
(function () {
    function rigidBody(b) {
        return {
            get mass() { return b.getMass(); },
            set mass(v) { b.setMass(v); },
            get linearVelocity() { return b.getLinearVelocity(); },
            set linearVelocity(v) { b.setLinearVelocity(v); },
            get angularVelocity() { return b.getAngularVelocity(); },
            set angularVelocity(v) { b.setAngularVelocity(v); },
            get gravityScale() { return b.getGravityScale(); },
            set gravityScale(v) { b.setGravityScale(v); },
            get useCCD() { return b.getUseCCD(); },
            set useCCD(v) { b.setUseCCD(!!v); },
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

    // Nav Agent (GPL-74): destination / target null with none; setDestination(position, run), stop().
    function navAgent(n) {
        return {
            get destination() { const d = n.getDestination(); return d === null || d === undefined ? null : d; },
            set destination(v) { n.setDestination(v === undefined ? null : v); },
            get target() { const t = n.getTarget(); return t ? entity(t) : null; },
            set target(v) { n.setTarget(v && v[host] ? v[host] : null); },
            get run() { return n.getRun(); },
            set run(v) { n.setRun(!!v); },
            get speed() { return n.getSpeed(); },
            set speed(v) { n.setSpeed(v); },
            get remainingDistance() { return n.getRemainingDistance(); },
            get status() { return n.getStatus(); },
            get arrived() { return n.getArrived(); },
            setDestination: (position, run) => n.setDestination(position, !!run),
            stop: () => n.stop(),
        };
    }

    // Enemy AI (GPL-74): states by name; alert(entity), forceState(name).
    function ai(a) {
        return {
            get state() { return a.getState(); },
            get stateTime() { return a.getStateTime(); },
            get target() { const t = a.getTarget(); return t ? entity(t) : null; },
            get seesTarget() { return a.getSeesTarget(); },
            get lastKnownPosition() { return a.getLastKnownPosition(); },
            get faction() { return a.getFaction(); },
            set faction(v) { a.setFaction(String(v)); },
            alert: (target) => (target && target[host] ? a.alert(target[host]) : false),
            forceState: (state) => a.forceState(String(state)),
        };
    }

    // Health (SCR-24): read only; combat changes it.
    function health(h) {
        return {
            get current() { return h.getCurrent(); },
            get max() { return h.getMax(); },
            get dead() { return h.getDead(); },
        };
    }

    const quaternion = (q) => (q ? { x: q.x, y: q.y, z: q.z, w: q.w } : null);

    // Animator: controller parameters; setters return false without a controller.
    function animator(a) {
        return {
            get hasController() { return a.getHasController(); },
            get state() { return a.getState(); },
            setFloat: (name, value) => a.setFloat(String(name), value),
            getFloat: (name) => a.getFloat(String(name)),
            setBool: (name, value) => a.setBool(String(name), !!value),
            getBool: (name) => a.getBool(String(name)),
            setTrigger: (name) => a.setTrigger(String(name)),
            play: (state) => { a.play(String(state)); },
            bonePosition: (bone) => a.bonePosition(String(bone)) || null,
            boneOrientation: (bone) => quaternion(a.boneOrientation(String(bone))),
        };
    }

    // UI element: visible and interactable read and write, focused reads, focus() asks for the focus.
    function uiElement(u) {
        return {
            get visible() { return u.getVisible(); },
            set visible(v) { u.setVisible(!!v); },
            get interactable() { return u.getInteractable(); },
            set interactable(v) { u.setInteractable(!!v); },
            get focused() { return u.getFocused(); },
            focus: () => { u.focus(); },
        };
    }

    // UI text input (GUI-42): text reads and writes, maxLength and keyboardOpen read.
    function uiTextInput(u) {
        return {
            get text() { return u.getText(); },
            set text(v) { u.setText(String(v)); },
            get maxLength() { return u.getMaxLength(); },
            get keyboardOpen() { return u.getKeyboardOpen(); },
        };
    }

    function uiProgressBar(b) {
        return {
            get value() { return b.getValue(); },
            set value(v) { b.setValue(v); },
        };
    }

    function uiSlider(s) {
        return {
            get value() { return s.getValue(); },
            set value(v) { s.setValue(v); },
            get min() { return s.getMin(); },
            get max() { return s.getMax(); },
            get step() { return s.getStep(); },
            set step(v) { s.setStep(v); },
            get enabled() { return s.getEnabled(); },
            set enabled(v) { s.setEnabled(Boolean(v)); },
            setRange: (min, max) => s.setRange(min, max),
        };
    }

    // UI button label (SCR-53): labelKey and labelArgs (strings; an '@some.key' arg is that key's localized text).
    function uiButton(b) {
        return {
            get labelKey() { return b.getLabelKey(); },
            set labelKey(v) { b.setLabelKey(String(v)); },
            get labelArgs() { return Array.from(b.getLabelArgs()); },
            set labelArgs(v) { b.setLabelArgs(Array.from(v, String)); },
        };
    }

    // A copy of a host vector's fields; writing one of them passes the whole copy to store.
    function storedVector(vector, fields, store) {
        const v = {};
        const out = {};
        for (const k of fields) {
            v[k] = vector[k];
            Object.defineProperty(out, k, {
                enumerable: true,
                get: () => v[k],
                set: (n) => { v[k] = n; store(v); },
            });
        }
        return out;
    }

    const storedColor = (color, store) => storedVector(color, ['x', 'y', 'z', 'w'], store);
    const toColor = (v) => ({ x: v.x, y: v.y, z: v.z, w: v.w === undefined ? 1 : v.w });

    // Material: color ({ x, y, z, w }) and emissive ({ x, y, z }); a field write stores it.
    function material(m) {
        return {
            get color() { return storedColor(m.getColor(), (v) => m.setColor(v)); },
            set color(v) { m.setColor(toColor(v)); },
            get emissive() { return storedVector(m.getEmissive(), ['x', 'y', 'z'], (v) => m.setEmissive(v)); },
            set emissive(v) { m.setEmissive(v); },
        };
    }

    // Renderer: model, material (null without a file) and loading read; setMaterial(null) shows the model's own.
    function renderer(r) {
        return {
            get model() { return r.getModel(); },
            get material() { return r.getMaterial(); },
            get loading() { return r.getLoading(); },
            setModel: (path) => { r.setModel(String(path)); },
            setMaterial: (path) => { r.setMaterial(path === null || path === undefined ? null : String(path)); },
        };
    }

    // Audio source: volume (0 to 1) and loops read and write, isPlaying reads.
    function audioSource(s) {
        return {
            get volume() { return s.getVolume(); },
            set volume(v) { s.setVolume(Number(v)); },
            get loops() { return s.getLoops(); },
            set loops(v) { s.setLoops(!!v); },
            get isPlaying() { return s.isPlaying(); },
            get position() { return s.getPosition(); },
            set position(v) { s.setPosition(Number(v)); },
            get pitch() { return s.getPitch(); },
            set pitch(v) { s.setPitch(Number(v)); },
            play: () => { s.play(); },
            stop: () => { s.stop(); },
            pause: () => { s.pause(); },
            fadeTo: (target, seconds) => { s.fadeTo(Number(target), Number(seconds)); },
        };
    }

    // UI text (SCR-38): key, args (strings), color ({ x, y, z, w }; a field write stores it) and visible.
    function uiText(u) {
        return {
            get key() { return u.getKey(); },
            set key(v) { u.setKey(String(v)); },
            get args() { return Array.from(u.getArgs()); },
            set args(v) { u.setArgs(Array.from(v, String)); },
            get color() { return storedColor(u.getColor(), (v) => u.setColor(v)); },
            set color(v) { u.setColor(toColor(v)); },
            get outlineColor() { return storedColor(u.getOutlineColor(), (v) => u.setOutlineColor(v)); },
            set outlineColor(v) { u.setOutlineColor(toColor(v)); },
            get outlineWidth() { return u.getOutlineWidth(); },
            set outlineWidth(v) { u.setOutlineWidth(Number(v)); },
            get shadowColor() { return storedColor(u.getShadowColor(), (v) => u.setShadowColor(v)); },
            set shadowColor(v) { u.setShadowColor(toColor(v)); },
            get shadowX() { return u.getShadowX(); },
            set shadowX(v) { u.setShadowX(Number(v)); },
            get shadowY() { return u.getShadowY(); },
            set shadowY(v) { u.setShadowY(Number(v)); },
            get visible() { return u.getVisible(); },
            set visible(v) { u.setVisible(!!v); },
        };
    }

    // World text: key, args (strings), text (shown while key is empty) and color, as in uiText.
    function worldText(t) {
        return {
            get key() { return t.getKey(); },
            set key(v) { t.setKey(String(v)); },
            get args() { return Array.from(t.getArgs()); },
            set args(v) { t.setArgs(Array.from(v, String)); },
            get text() { return t.getText(); },
            set text(v) { t.setText(String(v)); },
            get color() { return storedColor(t.getColor(), (v) => t.setColor(v)); },
            set color(v) { t.setColor(toColor(v)); },
        };
    }

    // Ragdoll: state 'ANIMATED' | 'RAGDOLL' | 'POWERED'; goLimp(), power(), recover() return false when already there.
    function ragdoll(r) {
        return {
            get state() { return r.getState(); },
            get limp() { return r.getLimp(); },
            get bonesBuilt() { return r.getBonesBuilt(); },
            goLimp: () => r.goLimp(),
            power: () => r.power(),
            recover: () => r.recover(),
        };
    }

    function character(c) {
        return {
            get traversal() { return c.getTraversal(); },
            get posture() { return c.getPosture(); },
            get swim() { return c.getSwim(); },
            get grounded() { return c.getGrounded(); },
        };
    }

    function destructible(d) {
        return { get broken() { return d.getBroken(); } };
    }

    // Particle emitter: burst(count) spawns at once without (re)starting emission.
    function particleEmitter(p) {
        return {
            get isPlaying() { return p.isPlaying(); },
            get particleCount() { return p.getParticleCount(); },
            get emissionRate() { return p.getEmissionRate(); },
            set emissionRate(v) { p.setEmissionRate(Number(v)); },
            get startColor() { return storedColor(p.getStartColor(), (v) => p.setStartColor(v)); },
            set startColor(v) { p.setStartColor(toColor(v)); },
            get endColor() { return storedColor(p.getEndColor(), (v) => p.setEndColor(v)); },
            set endColor(v) { p.setEndColor(toColor(v)); },
            get startSize() { return p.getStartSize(); },
            set startSize(v) { p.setStartSize(Number(v)); },
            get endSize() { return p.getEndSize(); },
            set endSize(v) { p.setEndSize(Number(v)); },
            get speedMin() { return p.getSpeedMin(); },
            set speedMin(v) { p.setSpeedMin(Number(v)); },
            get speedMax() { return p.getSpeedMax(); },
            set speedMax(v) { p.setSpeedMax(Number(v)); },
            get endSpeedScale() { return p.getEndSpeedScale(); },
            set endSpeedScale(v) { p.setEndSpeedScale(Number(v)); },
            get lifetimeMin() { return p.getLifetimeMin(); },
            set lifetimeMin(v) { p.setLifetimeMin(Number(v)); },
            get lifetimeMax() { return p.getLifetimeMax(); },
            set lifetimeMax(v) { p.setLifetimeMax(Number(v)); },
            get gravity() { return storedVector(p.getGravity(), ['x', 'y', 'z'], (v) => p.setGravity(v)); },
            set gravity(v) { p.setGravity(v); },
            get lit() { return p.getLit(); },
            set lit(v) { p.setLit(!!v); },
            get litBrightness() { return p.getLitBrightness(); },
            set litBrightness(v) { p.setLitBrightness(Number(v)); },
            play: () => { p.play(); },
            stop: () => { p.stop(); },
            clear: () => { p.clear(); },
            burst: (count) => p.burst(Math.trunc(Number(count)) | 0),
        };
    }

    // Follow camera: target (an entity or null), distance, fov, currentFov (read-only), yawOffset, the speed and corner view, trauma; shake(amount 0..1).
    function followCamera(c) {
        return {
            get target() { const t = c.getTarget(); return t ? entity(t) : null; },
            set target(v) { c.setTarget(v && v[host] ? v[host] : null); },
            get distance() { return c.getDistance(); },
            set distance(v) { c.setDistance(Number(v)); },
            get fov() { return c.getFov(); },
            set fov(v) { c.setFov(Number(v)); },
            get currentFov() { return c.getCurrentFov(); },
            get yawOffset() { return c.getYawOffset(); },
            set yawOffset(v) { c.setYawOffset(Number(v)); },
            get speedFov() { return c.getSpeedFov(); },
            set speedFov(v) { c.setSpeedFov(Number(v)); },
            get speedFovAt() { return c.getSpeedFovAt(); },
            set speedFovAt(v) { c.setSpeedFovAt(Number(v)); },
            get lookAhead() { return c.getLookAhead(); },
            set lookAhead(v) { c.setLookAhead(Number(v)); },
            get lookAheadMax() { return c.getLookAheadMax(); },
            set lookAheadMax(v) { c.setLookAheadMax(Number(v)); },
            get maxTrail() { return c.getMaxTrail(); },
            set maxTrail(v) { c.setMaxTrail(Number(v)); },
            get trauma() { return c.getTrauma(); },
            shake: (amount) => c.shake(Number(amount)),
        };
    }

    function vehicleDriver(d) {
        return {
            get skill() { return d.getSkill(); },
            set skill(v) { d.setSkill(Number(v)); },
            get driving() { return d.getDriving(); },
            set driving(v) { d.setDriving(!!v); },
            get path() { const p = d.getPath(); return p ? entity(p) : null; },
            set path(v) { d.setPath(v && v[host] ? v[host] : null); },
            get lap() { return d.getLap(); },
            set lap(v) { d.setLap(Math.trunc(Number(v))); },
            get distance() { return d.getDistance(); },
            putBack: () => d.putBack(),
        };
    }

    function drivingPath(p) {
        return {
            get length() { return p.getLength(); },
            distanceAt: (position) => p.distanceAt(position),
            pointAt: (distance, offset) => p.pointAt(Number(distance), offset === undefined ? 0 : Number(offset)),
            directionAt: (distance) => p.directionAt(Number(distance)),
        };
    }

    // Vehicle: throttle, steering, brake and handBrake write; the rest reads the last physics step (gear 0 neutral, -1 reverse).
    function vehicle(v) {
        return {
            get throttle() { return v.getThrottle(); },
            set throttle(n) { v.setThrottle(Number(n)); },
            get steering() { return v.getSteering(); },
            set steering(n) { v.setSteering(Number(n)); },
            get brake() { return v.getBrake(); },
            set brake(n) { v.setBrake(Number(n)); },
            get handBrake() { return v.getHandBrake(); },
            set handBrake(n) { v.setHandBrake(Number(n)); },
            get speed() { return v.getSpeed(); },
            get forward() { return v.getForward(); },
            get groundedWheels() { return v.getGroundedWheels(); },
            get rpm() { return v.getRpm(); },
            get gear() { return v.getGear(); },
            get wheels() { return Array.from(v.getWheels(), wheel); },
        };
    }

    // An element of vehicle.wheels: a copy; contactPoint and contactSurface are null while airborne.
    function wheel(w) {
        return {
            grounded: w.getGrounded(), compression: w.getCompression(), steerAngle: w.getSteerAngle(),
            angularVelocity: w.getAngularVelocity(), rotationAngle: w.getRotationAngle(), load: w.getLoad(),
            longitudinalSlip: w.getLongitudinalSlip(), lateralSlip: w.getLateralSlip(),
            contactPoint: w.getContactPoint(), contactSurface: w.getContactSurface(),
        };
    }

    // Mount rider: mount() / dismount() apply at the next gameplay update.
    function mountRider(m) {
        return {
            get mounted() { return m.getMounted(); },
            get carried() { return m.getCarried(); },
            get mountObject() { const o = m.getMountObject(); return o ? entity(o) : null; },
            get distance() { return m.getDistance(); },
            mount: () => m.mount(),
            dismount: () => m.dismount(),
        };
    }

    function collision(c) {
        return { self: entity(c.getSelf()), other: entity(c.getOther()), point: c.getPoint(), normal: c.getNormal(), impulse: c.getImpulse() };
    }

    // The argument of a contact callback (onCollisionEnter: a collision, the others: an entity).
    globalThis.__skateValue = function (v) {
        return typeof v.getImpulse === 'function' ? collision(v) : entity(v);
    };

    // Engine event payloads as plain objects: the typed ones by event name, every map by its content.
    // A payload this script emitted itself comes back as is.
    function payloadOf(name, p) {
        if (p === null || p === undefined || typeof p !== 'object') return p;
        const has = (...getters) => getters.every((g) => typeof p[g] === 'function');
        const optional = (e) => (e === null || e === undefined ? null : entity(e));
        switch (name) {
            case 'ai.state_changed':
                return has('getEntity', 'getFrom', 'getTo') ? { entity: entity(p.getEntity()), from: p.getFrom(), to: p.getTo() } : p;
            case 'ai.target_spotted':
                return has('getEntity', 'getTarget') ? { entity: entity(p.getEntity()), target: entity(p.getTarget()) } : p;
            case 'animation.event':
                return has('getEntity', 'getName', 'getState') ? { entity: entity(p.getEntity()), name: p.getName(), state: p.getState() } : p;
            case 'ui.clicked':
                return has('getEntity') ? { entity: entity(p.getEntity()) } : p;
            case 'ui.text_submitted':
                return has('getEntity', 'getText') ? { entity: entity(p.getEntity()), text: p.getText() } : p;
            case 'ui.value_changed':
                return has('getEntity', 'getValue') ? { entity: entity(p.getEntity()), value: p.getValue() } : p;
            case 'ui.focus_changed':
            case 'ui.hover_changed':
                return has('getFrom', 'getTo') ? { from: optional(p.getFrom()), to: optional(p.getTo()) } : p;
            case 'physics.collision':
                return has('getSelf', 'getOther', 'getPoint', 'getNormal', 'getImpulse') ? collision(p) : p;
            case 'physics.collision_ended':
            case 'physics.trigger_entered':
            case 'physics.trigger_exited':
                return has('getSelf', 'getOther') ? { self: entity(p.getSelf()), other: entity(p.getOther()) } : p;
            case 'physics.fractured':
                return has('getTarget', 'getAttacker', 'getPoint', 'getImpulse', 'getSurface') ? {
                    target: entity(p.getTarget()), attacker: optional(p.getAttacker()), point: p.getPoint(),
                    impulse: p.getImpulse(), surface: p.getSurface(),
                } : p;
            case 'stats.changed':
                return has('getOwner', 'getStat', 'getOld', 'getNew') ? { owner: p.getOwner(), stat: p.getStat(), old: p.getOld(), new: p.getNew() } : p;
            default:
                return typeof p.keySet === 'function' || isHostEntity(p) ? fromHost(p) : p;
        }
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
            get active() { return e.getActive(); },
            set active(v) { e.setActive(!!v); },
            get visible() { return e.getVisible(); },
            set visible(v) { e.setVisible(!!v); },
            get parent() { const p = e.getParent(); return p ? entity(p) : null; },
            get children() { return Array.from(e.getChildren()).map(entity); },
            // setParent(parent | null, keepWorldPosition = true)
            setParent(parent, keepWorldPosition) {
                if (parent !== null && parent !== undefined && !parent[host]) return false;
                return e.setParent(parent ? parent[host] : null, keepWorldPosition === undefined ? true : !!keepWorldPosition);
            },
            // rotation: live Euler degrees; orientation: a { x, y, z, w } copy of the same rotation.
            transform: {
                position: t.getPosition(), rotation: t.getRotation(), scale: t.getScale(),
                get orientation() { return quaternion(t.getOrientation()); },
                set orientation(q) { t.setOrientation(q); },
                setOrientation(q) { t.setOrientation(q); },
                get worldPosition() { return t.getWorldPosition(); },
                get worldOrientation() { return quaternion(t.getWorldOrientation()); },
            },
            getComponent(type) {
                const comp = e.component(type);
                if (comp === null || comp === undefined) return null;
                switch (type) {
                    case 'RigidBody': return rigidBody(comp);
                    case 'ScatterItem': return scatterItem(comp);
                    case 'NavAgent': return navAgent(comp);
                    case 'Ai': return ai(comp);
                    case 'Health': return health(comp);
                    case 'Animator': return animator(comp);
                    case 'AudioSource': return audioSource(comp);
                    case 'Material': return material(comp);
                    case 'Renderer': return renderer(comp);
                    case 'WorldText': return worldText(comp);
                    case 'UiText': return uiText(comp);
                    case 'UiElement': return uiElement(comp);
                    case 'UiTextInput': return uiTextInput(comp);
                    case 'UiButton': return uiButton(comp);
                    case 'UiSlider': return uiSlider(comp);
                    case 'UiProgressBar': return uiProgressBar(comp);
                    case 'Ragdoll': return ragdoll(comp);
                    case 'Character': return character(comp);
                    case 'Destructible': return destructible(comp);
                    case 'ParticleEmitter': return particleEmitter(comp);
                    case 'FollowCamera': return followCamera(comp);
                    case 'MountRider': return mountRider(comp);
                    case 'Vehicle': return vehicle(comp);
                    case 'VehicleDriver': return vehicleDriver(comp);
                    case 'DrivingPath': return drivingPath(comp);
                    default: return comp;
                }
            },
            hasComponent(type) { return e.component(type) !== null; },
            // A script component's fields, live: data('Coin').value += 1.
            data(type) {
                const m = e.data(String(type));
                if (m === null || m === undefined) return null;
                return new Proxy({}, {
                    get: (_, k) => (typeof k === 'string' ? m.get(k) : undefined),
                    set: (_, k, v) => { m.put(String(k), v); return true; },
                    has: (_, k) => m.get(String(k)) !== null,
                });
            },
        };
    }

    function cloudsOf(c) {
        return {
            get coverage() { return c.getCoverage(); },
            get density() { return c.getDensity(); },
            get transitioning() { return c.getTransitioning(); },
            applyPreset: (preset) => c.applyPreset(String(preset)),
            // transitionTo(preset, seconds) or transitionTo(coverage, density, seconds)
            transitionTo: (...args) => c.transitionTo(...args),
        };
    }
    function preloadOf(p) {
        return {
            get progress() { return p.getProgress(); },
            get ready() { return p.getReady(); },
            get cancelled() { return p.getCancelled(); },
            get failures() { return Array.from(p.getFailures()); },
        };
    }
    function sceneOf(scene) {
        return {
            get name() { return scene.getName(); },
            load: (name) => scene.load(String(name)),
            get clouds() { const c = scene.getClouds(); return c ? cloudsOf(c) : null; },
            find(name) { const e = scene.find(name); return e ? entity(e) : null; },
            findAll(name) { return Array.from(scene.findAll(name)).map(entity); },
            destroy(target) { return target && target[host] ? scene.destroy(target[host]) : false; },
            restart: () => scene.restart(),
            preload: (prefabs, onReady) => preloadOf(scene.preload(
                Array.from(prefabs, String), (p) => { if (onReady) onReady(preloadOf(p)); })),
            // spawn(prefab, position?, parent?) and spawnPrimitive(shape, position?, parent?, body = 'static')
            spawn(prefab, position, parent) {
                const e = scene.spawn(String(prefab), position ?? null, parent && parent[host] ? parent[host] : null);
                return e ? entity(e) : null;
            },
            spawnPrimitive(shape, position, parent, body) {
                const e = scene.spawnPrimitive(String(shape), position ?? null, parent && parent[host] ? parent[host] : null,
                    body === undefined ? 'static' : String(body));
                return e ? entity(e) : null;
            },
        };
    }
    function inputOf(input) {
        return {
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
            player: (n) => inputOf(input.player(n)),
            get playerCount() { return input.getPlayerCount(); },
            get isConnected() { return input.isConnected(); },
        };
    }
    function eventsOf(events) {
        return {
            on: (name, handler) => events.on(name, (payload) => { handler(payloadOf(name, payload)); }),
            emit: (name, payload) => events.emit(name, payload === undefined ? null : payload),
            publishNoise: (position, loudness) => events.publishNoise(position, loudness),
        };
    }
    function timeOf(time) {
        return {
            get deltaTime() { return time.getDeltaTime(); },
            get fixedDeltaTime() { return time.getFixedDeltaTime(); },
            get elapsed() { return time.getElapsed(); },
        };
    }
    function logOf(log) {
        return {
            info: (m) => log.info(String(m)),
            warn: (m) => log.warn(String(m)),
            error: (m) => log.error(String(m)),
        };
    }

    globalThis.__skateWrap = function (c) {
        const scene = c.getScene(), input = c.getInput(), physics = c.getPhysics();
        const events = c.getEvents(), time = c.getTime(), log = c.getLog(), random = c.getRandom();
        const props = c.getProperties(), state = c.getState(), saves = c.getSaves(), navigation = c.getNavigation();
        const game = c.getGame(), leaderboards = c.getLeaderboards(), net = c.getNet();

        return {
            entity: entity(c.getEntity()),
            scene: sceneOf(scene),
            input: inputOf(input),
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
            events: eventsOf(events),
            navigation: {
                findPath: (from, to) => {
                    const p = navigation.findPath(from, to);
                    return { points: Array.from(p.getPoints()), status: p.getStatus(), complete: p.getComplete(), length: p.getLength() };
                },
                nearestWalkable: (position, maxDistance) => {
                    const v = navigation.nearestWalkable(position, maxDistance === undefined ? 2 : maxDistance);
                    return v === null || v === undefined ? null : v;
                },
                isWalkable: (position) => navigation.isWalkable(position),
            },
            time: timeOf(time),
            log: logOf(log),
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
                // ctx.saves.data (SCR-40): kept in every save slot, put back by load.
                get: (k) => saves.getData().get(String(k)),
                set: (k, v) => { saves.getData().put(String(k), v); },
                remove: (k) => { saves.getData().remove(String(k)); },
            },
            game: {
                get masterVolume() { return game.getMasterVolume(); },
                set masterVolume(v) { game.setMasterVolume(v); },
                get musicVolume() { return game.getMusicVolume(); },
                set musicVolume(v) { game.setMusicVolume(Number(v)); },
                get effectsVolume() { return game.getEffectsVolume(); },
                set effectsVolume(v) { game.setEffectsVolume(Number(v)); },
                get uiVolume() { return game.getUiVolume(); },
                set uiVolume(v) { game.setUiVolume(Number(v)); },
                get frameRate() { return game.getFrameRate(); },
                set frameRate(v) { game.setFrameRate(String(v)); },
                get frameRates() { return Array.from(game.getFrameRates()); },
                get fullscreen() { return game.getFullscreen(); },
                set fullscreen(v) { game.setFullscreen(Boolean(v)); },
                get language() { return game.getLanguage(); },
                setLanguage: (language) => game.setLanguage(String(language)),
                get paused() { return game.getPaused(); },
                set paused(v) { game.setPaused(Boolean(v)); },
                quit: () => game.quit(),
            },
            leaderboards: leaderboardsOf(leaderboards),
            controls: controlsOf(c.getControls()),
            replay: replayOf(c.getReplay()),
            net: netOf(net),
            stats: statsOf(c.getStats()),
            quests: questsOf(c.getQuests()),
            currency: currencyOf(c.getCurrency()),
            shop: shopOf(c.getShop()),
            achievements: achievementsOf(c.getAchievements()),
            weapons: weaponsOf(c.getWeapons()),
            skills: skillsOf(c.getSkills()),
        };
    };

    // ctx.controls: listen([device], [timeout], onDone), rebind(action, binding, onConflict = 'reject', slot = -1),
    // add(action, binding, onConflict = 'reject', scale = 1), remove(action, slot).
    function controlsOf(controls) {
        const binding = (b) => (b === null || b === undefined ? null
            : { code: b.getCode(), device: b.getDevice(), name: b.getName(), scale: b.getScale() });
        const control = (a) => ({
            id: a.getId(), name: a.getName(), context: a.getContext(), category: a.getCategory(),
            project: a.getProject(), changed: a.getChanged(), bindings: Array.from(a.getBindings()).map(binding),
        });
        return {
            get actions() { return Array.from(controls.getActions()).map(control); },
            action: (id) => { const a = controls.action(String(id)); return a ? control(a) : null; },
            get listening() { return controls.getListening(); },
            listen: (...args) => {
                const onDone = args.pop();
                return controls.listen(String(args[0] ?? 'any'), Number(args[1] ?? 0), (b) => { onDone(binding(b)); });
            },
            cancel: () => { controls.cancel(); },
            conflicts: (action, code) => Array.from(controls.conflicts(String(action), String(code))),
            rebind: (action, code, onConflict, slot) =>
                controls.rebind(String(action), String(code), String(onConflict ?? 'reject'), slot ?? -1),
            add: (action, code, onConflict, scale) =>
                controls.add(String(action), String(code), String(onConflict ?? 'reject'), Number(scale ?? 1)),
            remove: (action, slot) => controls.remove(String(action), slot),
            reset: (action) => controls.reset(String(action)),
            resetAll: () => { controls.resetAll(); },
        };
    }

    function replayOf(replay) {
        const result = (v) => ({
            ok: v.getOk(), code: v.getCode(), name: v.getName(), uri: v.getUri(),
            neededMegabytes: v.getNeededMegabytes(), freeMegabytes: v.getFreeMegabytes(),
        });
        return {
            get isAvailable() { return replay.isAvailable(); },
            get canExport() { return replay.getCanExport(); },
            get seconds() { return replay.getSeconds(); },
            get isOpen() { return replay.isOpen(); },
            get isExporting() { return replay.isExporting(); },
            get presets() { return Array.from(replay.getPresets()); },
            open: () => replay.open(),
            export: (options, onDone) => {
                if (typeof options === 'function') { onDone = options; options = {}; }
                const o = options ?? {};
                replay.export(
                    String(o.preset ?? 'share'), Number(o.start ?? 0), Number(o.end ?? 1e9), Boolean(o.hud),
                    (progress, stage) => { o.onProgress?.(progress, stage); },
                    (video) => { onDone?.(result(video)); });
            },
            cancel: () => replay.cancel(),
        };
    }

    const isHostEntity = (v) => typeof v.getTransform === 'function' && typeof v.component === 'function';

    // Host maps and lists (engine event payloads, network payloads, shared values, player data) as plain objects and
    // arrays, at every depth, with their entities wrapped.
    function fromHost(v) {
        if (v === null || v === undefined || typeof v !== 'object') return v;
        if (isHostEntity(v)) return entity(v);
        if (typeof v.keySet === 'function') {
            const out = {};
            for (const k of Array.from(v.keySet())) out[String(k)] = fromHost(v.get(k));
            return out;
        }
        if (typeof v.length === 'number') return Array.from(v).map(fromHost);
        return v;
    }

    // ctx.net (SCR-47): the Kotlin names; shared is a live object (assign to write on the host, delete to remove).
    function netOf(n) {
        const player = (p) => ({
            id: p.getId(), name: p.getName(), isLocal: p.isLocal(), isHost: p.isHost(), pingMs: p.getPingMs(),
            ready: p.getReady(), data: fromHost(p.getData()),
        });
        const game = (g) => ({
            id: g.getId(), hostName: g.getHostName(), players: g.getPlayers(), maxPlayers: g.getMaxPlayers(),
            tags: fromHost(g.getTags()),
        });
        const opt = (v) => (v === undefined ? null : v);
        const target = (e) => (e && e[host] ? e[host] : null);
        return {
            get status() { return n.getStatus(); },
            get failure() { return n.getFailure(); },
            get failureCause() { return n.getFailureCause(); },
            get isOnline() { return n.isOnline(); },
            get isHost() { return n.isHost(); },
            get code() { return n.getCode(); },
            get time() { return n.getTime(); },
            get addresses() { return Array.from(n.getAddresses()); },
            get acceptingPlayers() { return n.getAcceptingPlayers(); },
            set acceptingPlayers(v) { n.setAcceptingPlayers(!!v); },
            get players() { return Array.from(n.getPlayers()).map(player); },
            get localPlayer() { return player(n.getLocalPlayer()); },
            get shared() {
                const m = n.getShared();
                return new Proxy({}, {
                    get: (_, k) => (typeof k === 'string' ? fromHost(m.get(k)) : undefined),
                    set: (_, k, v) => { m.put(String(k), opt(v)); return true; },
                    deleteProperty: (_, k) => { m.remove(String(k)); return true; },
                    has: (_, k) => m.containsKey(String(k)),
                });
            },
            host: (options) => n.host(options || {}),
            join: (code, options) => n.join(String(code), options || {}),
            joinAddress: (address, options) => n.joinAddress(String(address), options || {}),
            // findGames(tags?, onResult)
            findGames: (tags, onResult) => {
                if (typeof tags === 'function') { onResult = tags; tags = {}; }
                n.findGames(tags || {}, (games) => { onResult(Array.from(games).map(game)); });
            },
            joinGame: (g, options) => n.joinLobby(String(g.id), options || {}),
            joinLobby: (id, options) => n.joinLobby(String(id), options || {}),
            invite: () => n.invite(),
            leave: () => n.leave(),
            loadScene: (name) => n.loadScene(String(name)),
            player: (id) => { const p = n.player(id); return p ? player(p) : null; },
            setReady: (ready) => n.setReady(!!ready),
            setPlayerData: (key, value) => n.setPlayerData(String(key), opt(value)),
            send: (name, payload, to) => n.send(String(name), opt(payload), to === undefined || to === null ? null : to),
            on: (name, handler) => n.on(String(name), (from, payload) => { handler(from, fromHost(payload)); }),
            input: (id) => { const i = n.input(id); return i ? inputOf(i) : null; },
            // spawn(prefab, owner = 0, position?, rotation?)
            spawn: (prefab, owner, position, rotation) => {
                const e = n.spawn(String(prefab), owner === undefined || owner === null ? 0 : owner, opt(position), opt(rotation));
                return e ? entity(e) : null;
            },
            despawn: (e) => (target(e) ? n.despawn(target(e)) : false),
            owner: (e) => (target(e) ? n.owner(target(e)) : null),
            isMine: (e) => (target(e) ? n.isMine(target(e)) : false),
            setOwner: (e, id) => (target(e) ? n.setOwner(target(e), id) : false),
        };
    }

    // ctx.leaderboards (SCR-46): optional arguments may be left out before the callback; results are plain objects.
    function leaderboardsOf(lb) {
        const none = () => {};
        const entry = (e) => ({
            rank: e.getRank(), name: e.getName(), score: e.getScore(), isMe: e.isMe(), details: Array.from(e.getDetails()),
        });
        const page = (r) => ({ online: r.getOnline(), entries: Array.from(r.getEntries()).map(entry) });
        const submitted = (r) => ({ ok: r.getOk(), online: r.getOnline(), rank: r.getRank(), improved: r.getImproved() });
        const paged = (call, fallback) => (board, n, onResult) => {
            if (typeof n === 'function') { onResult = n; n = fallback; }
            call(String(board), n === undefined || n === null ? fallback : n, (r) => { (onResult || none)(page(r)); });
        };
        return {
            get isOnline() { return lb.isOnline(); },
            get name() { return lb.getName(); },
            setName: (name, onDone) => { lb.setName(String(name), (ok) => { (onDone || none)(ok); }); },
            submit: (board, score, details, onDone) => {
                if (typeof details === 'function') { onDone = details; details = undefined; }
                lb.submit(String(board), Math.round(Number(score)), Array.from(details || []), (r) => { (onDone || none)(submitted(r)); });
            },
            top: paged((b, n, cb) => lb.top(b, n, cb), 10),
            aroundMe: paged((b, n, cb) => lb.aroundMe(b, n, cb), 4),
        };
    }

    function statsOf(s) {
        return {
            get: (stat) => s.get(String(stat)),
            base: (stat) => s.base(String(stat)),
            setBase: (stat, value) => { s.setBase(String(stat), value); },
            addModifier: (stat, op, amount, source = '', duration = 0) => {
                if (typeof stat === 'object') s.addModifier(stat);
                else s.addModifier(String(stat), String(op), amount, String(source), duration);
            },
            removeBySource: (source) => s.removeBySource(String(source)),
            of: (target) => {
                if (!target || !target[host]) throw new TypeError('ctx.stats.of: entity expected');
                return statsOf(s.of(target[host]));
            },
            onChanged: (handler) => { s.onChanged((stat, old, now) => { handler(stat, old, now); }); },
        };
    }

    function questsOf(q) {
        return {
            start: (id) => { q.start(String(id)); },
            report: (quest, objective, amount = 1) => { q.report(String(quest), String(objective), amount); },
            complete: (quest, objective) => { q.complete(String(quest), String(objective)); },
            fail: (id) => { q.fail(String(id)); },
            state: (id) => q.state(String(id)),
            progress: (quest, objective) => q.progress(String(quest), String(objective)),
            rewards: (id) => Array.from(q.rewards(String(id)))
                .map((r) => ({ kind: r.getKind(), id: r.getId(), amount: r.getAmount() })),
            onCompleted: (handler) => { q.onCompleted((id) => { handler(id); }); },
        };
    }

    function skillsOf(s) {
        return {
            get level() { return s.getLevel(); },
            get xp() { return Number(s.getXp()); },
            get xpToNext() { return Number(s.getXpToNext()); },
            get points() { return s.getPoints(); },
            rank: (skill) => s.rank(String(skill)),
            canUnlock: (skill) => s.canUnlock(String(skill)),
            unlock: (skill) => s.unlock(String(skill)),
            refund: (skill) => s.refund(String(skill)),
            respec: (tree = '') => s.respec(String(tree)),
            grant: (skill) => { s.grant(String(skill)); },
            addXp: (amount) => { s.addXp(whole(amount)); },
            addPoints: (amount) => { s.addPoints(whole(amount)); },
            activate: (skill) => s.activate(String(skill)),
            canActivate: (skill) => s.canActivate(String(skill)),
            cooldown: (skill) => s.cooldown(String(skill)),
            setSlot: (slot, skill = '') => { s.setSlot(String(slot), String(skill)); },
            of: (target) => {
                if (!target || !target[host]) throw new TypeError('ctx.skills.of: entity expected');
                return skillsOf(s.of(target[host]));
            },
            onUnlocked: (handler) => { s.onUnlocked((skill, rank) => { handler(skill, rank); }); },
            onLevelUp: (handler) => { s.onLevelUp((level, points) => { handler(level, points); }); },
            onActivated: (handler) => { s.onActivated((skill, rank) => { handler(skill, rank); }); },
        };
    }

    // JS has no integer type: amounts drop their fraction, as in Lua (+ 0 turns -0 into 0).
    const whole = (n) => Math.trunc(n) + 0;

    function currencyOf(c) {
        return {
            balance: (id) => Number(c.balance(String(id))),
            add: (id, amount) => Number(c.add(String(id), whole(amount))),
            spend: (id, amount) => c.spend(String(id), whole(amount)),
            canAfford: (cost) => c.canAfford(cost),
            onChanged: (handler) => { c.onChanged((id, old, now) => { handler(id, Number(old), Number(now)); }); },
        };
    }

    function shopOf(s) {
        return {
            buy: (shop, item, quantity = 1) => s.buy(String(shop), String(item), whole(quantity)),
            sell: (shop, item, quantity = 1) => s.sell(String(shop), String(item), whole(quantity)),
            stock: (shop, item) => s.stock(String(shop), String(item)),
            onPurchased: (handler) => { s.onPurchased((shop, item, quantity) => { handler(shop, item, quantity); }); },
        };
    }

    function achievementsOf(a) {
        return {
            report: (id, amount = 1) => { a.report(String(id), whole(amount)); },
            unlock: (id) => { a.unlock(String(id)); },
            progress: (id) => a.progress(String(id)),
            goal: (id) => a.goal(String(id)),
            isUnlocked: (id) => a.isUnlocked(String(id)),
            onUnlocked: (handler) => { a.onUnlocked((id) => { handler(id); }); },
        };
    }

    function weaponsOf(w) {
        return {
            get active() { return w.getActive(); },
            get owned() { return Array.from(w.getOwned()); },
            has: (weapon) => w.has(String(weapon)),
            give: (weapon, ammo = 0) => w.give(String(weapon), whole(ammo)),
            fire: (hold = false) => { w.fire(!!hold); },
            releaseFire: () => { w.releaseFire(); },
            reload: () => { w.reload(); },
            detonate: () => { w.detonate(); },
            switchTo: (weapon) => w.switchTo(String(weapon)),
            ammo: (weapon = '') => {
                const a = w.ammo(String(weapon));
                return { magazine: a.getMagazine(), reserve: a.getReserve() };
            },
            onFired: (handler) => { w.onFired((weapon) => { handler(weapon); }); },
            onHit: (handler) => { w.onHit((weapon, target, damage) => { handler(weapon, entity(target), damage); }); },
        };
    }

    // Project scripts (Code/*.ts): the hooks of an exported register(hooks). Arrays and plain objects are passed as
    // is; actions become ScriptAction through hooks.action.
    function systemContext(c) {
        return {
            entities: Array.from(c.getEntities()).map(entity),
            scene: sceneOf(c.getScene()),
            input: inputOf(c.getInput()),
            events: eventsOf(c.getEvents()),
            time: timeOf(c.getTime()),
            log: logOf(c.getLog()),
        };
    }

    globalThis.__skateHooks = function (h) {
        return {
            component: (type, fields, replicated) =>
                h.component(String(type), fields, Array.from(replicated || []).map(String)),
            system: (name, requires, phase, update) => {
                if (typeof phase === 'function') { update = phase; phase = 'update'; }
                return h.system(String(name), Array.from(requires), String(phase === undefined ? 'update' : phase),
                    (c, dt) => { update(systemContext(c), dt); });
            },
            actionPreset: (id, actions) => h.actionPreset(String(id), Array.from(actions).map((a) =>
                h.action(String(a.id), Array.from(a.keys || []), Array.from(a.buttons || []), Array.from(a.axes || [])))),
            itemSet: (id, paths) => h.itemSet(String(id), Array.from(paths).map(String)),
            option: (id, values, def, labelKey, onChange) =>
                h.option(String(id), Array.from(values).map(String), String(def), String(labelKey), (v) => { onChange(v); }),
            on: (event, handler) => { h.on(String(event), (payload) => { handler(payloadOf(String(event), payload)); }); },
        };
    };
})();
