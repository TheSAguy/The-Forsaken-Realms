package forge.adventure.world;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.utils.IntMap;
import forge.adventure.data.BiomeData;
import forge.adventure.data.BiomeStructureData;
import forge.adventure.data.BiomeTerrainData;
import forge.adventure.util.Config;
import forge.gui.FThreads;

import java.io.IOException;
import java.io.Serializable;
import java.util.ArrayList;

/**
 * class that will create auto tiles and render the biomes in chunks
 */
public class BiomeTexture implements Serializable {
    // Save compatibility: pinned 2026-09-03 (round 90) at the value derived from the v1.04 class shape so save compatibility no longer depends on the class not changing.
    private static final long serialVersionUID = 8308191006452792354L;

    private final BiomeData data;
    private final int tileSize;
    public Pixmap emptyPixmap = null;
    ArrayList<ArrayList<Pixmap>> images = new ArrayList<>();
    ArrayList<ArrayList<Pixmap>> smallImages = new ArrayList<>();
    ArrayList<IntMap<Pixmap>> edgeImages = new ArrayList<>();
    /** Round 300: the image index of each BiomeData.overlays entry (-1 where its region is missing). */
    private final ArrayList<Integer> overlayImages = new ArrayList<>();
    /** Round 528: image index -> whether its full (center) tile covers the whole cell; filled on first ask. Transient - a
     *  loaded texture regenerates its images and starts it afresh. */
    private transient IntMap<Boolean> centerOpaque;

    public BiomeTexture(BiomeData data, int tileSize) {
        this.data = data;
        this.tileSize=tileSize;
        generate();


    }

    private void writeObject(java.io.ObjectOutputStream out) throws IOException {

    }

    private void readObject(java.io.ObjectInputStream in) throws IOException, ClassNotFoundException {
        generate();

    }

    private void generate() {
        FThreads.invokeInEdtNowOrLater(() -> {
            centerOpaque = null; // round 528: new images, new answers

            if (images != null) {
                for (ArrayList<Pixmap> val : images) {

                    for (Pixmap img : val) {
                        img.dispose();
                    }
                }
                images.clear();
            }
            images = new ArrayList<>();
            if (smallImages != null) {
                for (ArrayList<Pixmap> val : smallImages) {

                    for (Pixmap img : val) {
                        img.dispose();
                    }
                }
                smallImages.clear();
            }
            smallImages = new ArrayList<>();
            if (edgeImages != null) {
                for (IntMap<Pixmap> val : edgeImages) {

                    for (IntMap.Entry<Pixmap> img : new IntMap.Entries<Pixmap>(val)) {
                        img.value.dispose();
                    }
                }
                edgeImages.clear();
            }
            edgeImages = new ArrayList<>();

            ArrayList<TextureAtlas.AtlasRegion> regions =new ArrayList<>();
            ArrayList<TextureAtlas> source =new ArrayList<>();
            regions.add(Config.instance().getAtlas(data.tilesetAtlas).findRegion(data.tilesetName));
            source.add(Config.instance().getAtlas(data.tilesetAtlas));
            if(data.terrain!=null)
            {
                for(BiomeTerrainData terrain:data.terrain)
                {
                    TextureAtlas.AtlasRegion region = Config.instance().getAtlas(data.tilesetAtlas).findRegion(terrain.spriteName);
                    if(region==null)
                    {
                        System.err.print("Can not find sprite "+terrain.spriteName);
                        continue;
                    }
                    regions.add(region);
                    source.add(Config.instance().getAtlas(data.tilesetAtlas));
                }
            }
            if(data.structures!=null)
            {
                for(BiomeStructureData structureData:data.structures)
                {
                    BiomeStructure structure=new BiomeStructure(structureData,0,0,0);
                    TextureAtlas atlas=structure.atlas ();
                    for(BiomeStructureData.BiomeStructureDataMapping mapping:structure.mapping())
                    {
                        TextureAtlas.AtlasRegion region = atlas.findRegion(mapping.name);
                        if(region==null)
                        {
                            System.err.print("Can not find sprite "+mapping.name);
                            continue;
                        }
                        regions.add(region);
                        source.add(atlas);
                    }
                }
            }

            // Round 300: overlay patches come after everything a save can index (ground, terrain[], structures), so
            // their images never collide with a stored terrain index.
            overlayImages.clear();
            if (data.overlays != null) {
                for (BiomeTerrainData overlay : data.overlays) {
                    TextureAtlas.AtlasRegion region = Config.instance().getAtlas(data.tilesetAtlas).findRegion(overlay.spriteName);
                    if (region == null) {
                        System.err.println("[TFR-Terrain] overlay " + overlay.spriteName + " not found in " + data.tilesetAtlas);
                        overlayImages.add(-1);
                        continue;
                    }
                    overlayImages.add(regions.size());
                    regions.add(region);
                    source.add(Config.instance().getAtlas(data.tilesetAtlas));
                }
            }
            for (TextureAtlas.AtlasRegion region : regions) {
                ArrayList<Pixmap> pics = new ArrayList<>();
                ArrayList<Pixmap> spics = new ArrayList<>();
                if(!region.getTexture().getTextureData().isPrepared())
                    region.getTexture().getTextureData().prepare();
                Pixmap completePicture = region.getTexture().getTextureData().consumePixmap();
                // Round 300: cut from the region at THIS texture's tile size - see atTileSize().
                Pixmap sheet = atTileSize(completePicture, region);
                for (int y = 0; y < 4; y++) {
                    for (int x = 0; x < 3; x++) {
                        Pixmap subPixmap = new Pixmap(tileSize, tileSize, Pixmap.Format.RGBA8888);
                        subPixmap.drawPixmap(sheet, 0, 0, x * tileSize, y * tileSize, tileSize, tileSize);
                        pics.add(subPixmap);
                    }
                }
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 6; x++) {
                        Pixmap subPixmap = new Pixmap(tileSize / 2, tileSize / 2, Pixmap.Format.RGBA8888);
                        subPixmap.drawPixmap(sheet, 0, 0, x * tileSize / 2, y * tileSize / 2, tileSize / 2, tileSize / 2);
                        spics.add(subPixmap);
                    }
                }
                images.add(pics);
                smallImages.add(spics);
                edgeImages.add(new IntMap<>());

                sheet.dispose();
                completePicture.dispose();
            }
        });
    }

    /**
     * Round 300 (user: "do the 2x renderer"): the region as its own pixmap of 3 x 4 tiles at this texture's tileSize.
     * An autotile region is 3 tiles wide, so a sheet's own tile size is its width / 3 - a 16 px sheet under a 2x
     * terrain is enlarged pixel-exact (nearest neighbor) and looks exactly as it did; a 32 px sheet is copied as is.
     */
    private Pixmap atTileSize(Pixmap page, TextureAtlas.AtlasRegion region) {
        Pixmap out = new Pixmap(3 * tileSize, 4 * tileSize, Pixmap.Format.RGBA8888);
        out.setBlending(Pixmap.Blending.None);
        out.setFilter(Pixmap.Filter.NearestNeighbour);
        int srcW = region.getRegionWidth();
        int srcH = region.getRegionHeight();
        if (srcW <= 0 || srcH <= 0) {
            // An entry with a position but no size line (common blue_structures.atlas "dune2"): the old cutter read
            // tiles by position only, so it still drew - read it as the stock 16 px autotile, 48 x 64, like it did.
            srcW = 48;
            srcH = 64;
        }
        out.drawPixmap(page, region.getRegionX(), region.getRegionY(), srcW, srcH, 0, 0, 3 * tileSize, 4 * tileSize);
        out.setBlending(Pixmap.Blending.SourceOver);
        return out;
    }

    /** Round 300: the image index to draw BiomeData.overlays[k] with, or -1. */
    public int overlayImage(int k) {
        return k >= 0 && k < overlayImages.size() ? overlayImages.get(k) : -1;
    }

    /**
     * Round 528 (the user, with two screenshots: "when there are large areas with Terrain Structures, the map creates
     * these black spots"): does image {@code subIndex}'s full tile - the one a tile surrounded on all eight sides draws -
     * cover the whole cell? World.collectDrawingInfo lets a fully surrounded layer hide everything under it, which is
     * right for ground and for a solid forest sheet, but this plane's vine and dead-tree structures are plants on
     * see-through tiles: deep inside such an area the ground was skipped and the gaps drew black. Any pixel not fully
     * opaque answers false; an image not loaded yet answers true (the old assumption) and is asked again later.
     */
    public boolean isCenterOpaque(int subIndex) {
        if (subIndex < 0 || subIndex >= images.size() || images.get(subIndex).size() <= BigPictures.Center.value)
            return true;
        if (centerOpaque == null)
            centerOpaque = new IntMap<>();
        Boolean known = centerOpaque.get(subIndex);
        if (known != null)
            return known;
        Pixmap center = images.get(subIndex).get(BigPictures.Center.value);
        boolean opaque = true;
        for (int y = 0; y < center.getHeight() && opaque; y++)
            for (int x = 0; x < center.getWidth(); x++)
                if ((center.getPixel(x, y) & 0xff) != 0xff) {
                    opaque = false;
                    break;
                }
        centerOpaque.put(subIndex, opaque);
        if (!opaque)
            System.out.println("[TFR-Terrain] " + (data == null ? "?" : data.name) + " image " + subIndex
                    + ": its full tile is see-through - the ground is drawn under it");
        return opaque;
    }

    public Pixmap getPixmap(int biomeSubIndex) {
        if (biomeSubIndex >= edgeImages.size() || biomeSubIndex < 0) {
            if(emptyPixmap==null)
                emptyPixmap=new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            return emptyPixmap;
        }
        return images.get(biomeSubIndex).get(BigPictures.Center.value);
    }

    /** Whether the full tile of this terrain completely hides whatever is drawn below it. Engine merge 12.16: upstream
     *  #13300's question, answered by TFR's round 528 isCenterOpaque (its cache is transient: this class is saved). */
    public boolean isOpaque(int biomeSubIndex) {
        return isCenterOpaque(biomeSubIndex);
    }

    public void drawPixmapOn(int biomeSubIndex, int neighbors, Pixmap subPixmap) {

        int id = (neighbors * 100);
        if (biomeSubIndex >= edgeImages.size() || biomeSubIndex < 0) {
            return;
        }
        if (edgeImages.get(biomeSubIndex).containsKey(id))
            return;
        int tileSize = subPixmap.getHeight();
        switch (neighbors) {
            case 0b111_111_111:
                subPixmap.drawPixmap(images.get(biomeSubIndex).get(BigPictures.Center.value), 0, 0);
                break;
            case 0b111_111_000://bot is missing
                subPixmap.drawPixmap(images.get(biomeSubIndex).get(BigPictures.BottomEdge.value), 0, 0);
                break;
            case 0b000_111_111://top is missing
                subPixmap.drawPixmap(images.get(biomeSubIndex).get(BigPictures.TopEdge.value), 0, 0);
                break;
            case 0b011_011_011://left is missing
                subPixmap.drawPixmap(images.get(biomeSubIndex).get(BigPictures.LeftEdge.value), 0, 0);
                break;
            case 0b110_110_110://right is missing
                subPixmap.drawPixmap(images.get(biomeSubIndex).get(BigPictures.RightEdge.value), 0, 0);
                break;
            case 0b010_111_010://cross
                subPixmap.drawPixmap(images.get(biomeSubIndex).get(BigPictures.InnerEdges.value), 0, 0);
                break;
            case 0b001_011_111://top Left
                subPixmap.drawPixmap(images.get(biomeSubIndex).get(BigPictures.LeftTopEdge.value), 0, 0);
                break;
            case 0b100_110_111://top Right
                subPixmap.drawPixmap(images.get(biomeSubIndex).get(BigPictures.RightTopEdge.value), 0, 0);
                break;
            case 0b111_011_001://bottom Left
                subPixmap.drawPixmap(images.get(biomeSubIndex).get(BigPictures.LeftBottomEdge.value), 0, 0);
                break;
            case 0b111_110_100://bottom Right
                subPixmap.drawPixmap(images.get(biomeSubIndex).get(BigPictures.RightBottomEdge.value), 0, 0);
                break;
            default: {
                switch (neighbors & 0b110_100_000)//topLeftNeighbors
                {
                    case 0b000_000_000:
                    case 0b100_000_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.LeftTopEdge00.value), 0, 0);
                        break;
                    case 0b010_000_000:
                    case 0b110_000_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.LeftEdge00.value), 0, 0);
                        break;
                    case 0b000_100_000:
                    case 0b100_100_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.TopEdge00.value), 0, 0);
                        break;
                    case 0b010_100_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.InnerTopLeftEdge.value), 0, 0);
                        break;
                    case 0b110_100_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.Center00.value), 0, 0);
                        break;
                }

                switch (neighbors & 0b011_001_000)//topRightNeighbors
                {
                    case 0b000_000_000:
                    case 0b001_000_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.RightTopEdge10.value), tileSize / 2, 0);
                        break;
                    case 0b011_000_000:
                    case 0b010_000_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.RightEdge10.value), tileSize / 2, 0);
                        break;
                    case 0b001_001_000:
                    case 0b000_001_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.TopEdge10.value), tileSize / 2, 0);
                        break;
                    case 0b010_001_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.InnerTopRightEdge.value), tileSize / 2, 0);
                        break;
                    case 0b011_001_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.Center10.value), tileSize / 2, 0);
                        break;
                }
                switch (neighbors & 0b000_100_110) {//bottomLeftNeighbors
                    case 0b000_000_000:
                    case 0b000_000_100:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.LeftBottomEdge01.value), 0, tileSize / 2);
                        break;
                    case 0b000_100_100:
                    case 0b000_100_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.BottomEdge01.value), 0, tileSize / 2);
                        break;
                    case 0b000_000_110:
                    case 0b000_000_010:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.LeftEdge01.value), 0, tileSize / 2);
                        break;
                    case 0b000_100_010:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.InnerBottomLeftEdge.value), 0, tileSize / 2);
                        break;
                    case 0b000_100_110:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.Center01.value), 0, tileSize / 2);
                        break;
                }
                switch (neighbors & 0b000_001_011) {//bottomRightNeighbors
                    case 0b000_000_000:
                    case 0b000_000_001:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.RightBottomEdge11.value), tileSize / 2, tileSize / 2);
                        break;
                    case 0b000_001_001:
                    case 0b000_001_000:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.BottomEdge11.value), tileSize / 2, tileSize / 2);
                        break;
                    case 0b000_000_011:
                    case 0b000_000_010:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.RightEdge11.value), tileSize / 2, tileSize / 2);
                        break;
                    case 0b000_001_010:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.InnerBottomRightEdge.value), tileSize / 2, tileSize / 2);
                        break;
                    case 0b000_001_011:
                        subPixmap.drawPixmap(smallImages.get(biomeSubIndex).get(SmallPictures.Center11.value), tileSize / 2, tileSize / 2);
                        break;
                }
            }
        }
        //noinspection ConstantConditions
        if (false)//debug neighbors
        {
            subPixmap.setColor(Color.GREEN);
            subPixmap.drawLine(1, 1, tileSize - 1, 1);
            subPixmap.drawLine(1, 1, 1, tileSize - 1);
            subPixmap.drawLine(tileSize - 1, 1, tileSize - 1, tileSize - 1);
            subPixmap.drawLine(1, tileSize - 1, tileSize - 1, tileSize - 1);
            subPixmap.setColor(new Color(1, 0, 0, 0.1f));
            if ((neighbors & 0b100_000_000) > 0) {
                subPixmap.fillRectangle(0, 0, tileSize / 3, tileSize / 3);
            }
            if ((neighbors & 0b010_000_000) > 0) {
                subPixmap.fillRectangle(tileSize / 3, 0, tileSize / 3, tileSize / 3);
            }
            if ((neighbors & 0b001_000_000) > 0) {
                subPixmap.fillRectangle((tileSize / 3) * 2, 0, tileSize / 3, tileSize / 3);
            }
            if ((neighbors & 0b000_100_000) > 0) {
                subPixmap.fillRectangle(0, tileSize / 3, tileSize / 3, tileSize / 3);
            }
            if ((neighbors & 0b000_010_000) > 0) {
                subPixmap.fillRectangle(tileSize / 3, tileSize / 3, tileSize / 3, tileSize / 3);
            }
            if ((neighbors & 0b000_001_000) > 0) {
                subPixmap.fillRectangle((tileSize / 3) * 2, tileSize / 3, tileSize / 3, tileSize / 3);
            }
            if ((neighbors & 0b000_000_100) > 0) {
                subPixmap.fillRectangle(0, (tileSize / 3) * 2, tileSize / 3, tileSize / 3);
            }
            if ((neighbors & 0b000_000_010) > 0) {
                subPixmap.fillRectangle(tileSize / 3, (tileSize / 3) * 2, tileSize / 3, tileSize / 3);
            }
            if ((neighbors & 0b000_000_001) > 0) {
                subPixmap.fillRectangle((tileSize / 3) * 2, (tileSize / 3) * 2, tileSize / 3, tileSize / 3);
            }

        }
        edgeImages.get(biomeSubIndex).put(biomeSubIndex, subPixmap);

    }

    enum BigPictures {
        Empty1(0),
        Empty2(1),
        InnerEdges(2),
        LeftTopEdge(3),
        TopEdge(4),
        RightTopEdge(5),
        LeftEdge(6),
        Center(7),
        RightEdge(8),
        LeftBottomEdge(9),
        BottomEdge(10),
        RightBottomEdge(11);

        public final int value;

        BigPictures(int i) {
            value = i;
        }
    }


    enum SmallPictures {
        Empty1(0),
        Empty2(1),
        Empty3(2),
        Empty4(3),
        InnerTopLeftEdge(4),
        InnerTopRightEdge(5),
        Empty5(6),
        Empty6(7),
        Empty7(8),
        Empty8(9),
        InnerBottomLeftEdge(10),
        InnerBottomRightEdge(11),
        LeftTopEdge00(12),
        LeftTopEdge10(13),
        TopEdge00(14),
        TopEdge10(15),
        RightTopEdge00(16),
        RightTopEdge10(17),
        LeftTopEdge01(18),
        LeftTopEdge11(19),
        TopEdge01(20),
        TopEdge11(21),
        RightTopEdge01(22),
        RightTopEdge11(23),
        LeftEdge00(24),
        LeftEdge10(25),
        Center00(26),
        Center10(27),
        RightEdge00(28),
        RightEdge10(29),
        LeftEdge01(30),
        LeftEdge11(31),
        Center01(32),
        Center11(33),
        RightEdge01(34),
        RightEdge11(35),
        LeftBottomEdge00(36),
        LeftBottomEdge10(37),
        BottomEdge00(38),
        BottomEdge10(39),
        RightBottomEdge00(40),
        RightBottomEdge10(41),
        LeftBottomEdge01(42),
        LeftBottomEdge11(43),
        BottomEdge01(44),
        BottomEdge11(45),
        RightBottomEdge01(46),
        RightBottomEdge11(47);

        public final int value;

        SmallPictures(int i) {
            value = i;
        }
    }
}
