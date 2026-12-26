# Axiom editor

- Keep Axiom and ImGui references here. Axiom supplies the services and bindings at runtime. Register after its common entrypoint and use the API class loader for service discovery. Test with and without Axiom on Fabric.
- Axiom keeps its camera, tool and selection through an editor toggle. Leave the editor on the next tick to open the full Minecraft screen because Axiom resizes the viewport and takes mouse clicks. Clear the pending edit when leaving. Never carry an Apply across editor visits or worlds.
- Keep solving and painting on private settings off the client thread. Build the block states on the client thread. Only explicit carve positions clear blocks. Holes in paint leave the world alone.
- Axiom does not apply selections or masks to API changes. Its destination mask includes the selection and, while Tool Masks is open, its filters. Check Lua errors as well as the mask result. Refuse the whole edit if the mask cannot be read. Recompute the changes before Apply and compare both old and new states.
- Send one block region through Axiom for its server checks and history. Never also call Curve Generator placement or its command fallback. The block API cannot place cushion entities.
