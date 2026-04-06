import { motion } from 'motion/react';

interface MetadataProps {
  centerX: number;
  centerY: number;
  centerZ: number;
  rotationX: number;
  rotationY: number;
  rotationZ: number;
  pointCount: number;
}

export function MetadataPanel({
  centerX,
  centerY,
  centerZ,
  rotationX,
  rotationY,
  rotationZ,
  pointCount,
}: MetadataProps) {
  const formatValue = (value: number) => value.toFixed(3);
  
  return (
    <motion.div
      initial={{ opacity: 0, y: 20 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.4 }}
      className="bg-zinc-900/80 backdrop-blur-sm rounded-lg p-4 border border-cyan-500/20"
    >
      <h3 className="text-cyan-400 font-semibold mb-4 text-sm tracking-wide uppercase">
        Point Cloud Metadata
      </h3>
      
      <div className="space-y-3">
        {/* Point Count */}
        <div className="bg-zinc-950/50 rounded p-3 border border-cyan-500/10">
          <div className="text-zinc-500 text-xs mb-1">Points</div>
          <div className="text-cyan-300 font-mono">{pointCount.toLocaleString()}</div>
        </div>
        
        {/* Center Coordinates */}
        <div className="bg-zinc-950/50 rounded p-3 border border-cyan-500/10">
          <div className="text-zinc-500 text-xs mb-2">Center Coordinates</div>
          <div className="grid grid-cols-3 gap-2">
            <div>
              <div className="text-red-400 text-xs mb-1">X</div>
              <div className="text-white font-mono text-sm">{formatValue(centerX)}</div>
            </div>
            <div>
              <div className="text-green-400 text-xs mb-1">Y</div>
              <div className="text-white font-mono text-sm">{formatValue(centerY)}</div>
            </div>
            <div>
              <div className="text-cyan-400 text-xs mb-1">Z</div>
              <div className="text-white font-mono text-sm">{formatValue(centerZ)}</div>
            </div>
          </div>
        </div>
        
        {/* Rotation Angles */}
        <div className="bg-zinc-950/50 rounded p-3 border border-cyan-500/10">
          <div className="text-zinc-500 text-xs mb-2">Rotation Angles (deg)</div>
          <div className="grid grid-cols-3 gap-2">
            <div>
              <div className="text-red-400 text-xs mb-1">Pitch</div>
              <div className="text-white font-mono text-sm">{formatValue(rotationX)}°</div>
            </div>
            <div>
              <div className="text-green-400 text-xs mb-1">Yaw</div>
              <div className="text-white font-mono text-sm">{formatValue(rotationY)}°</div>
            </div>
            <div>
              <div className="text-cyan-400 text-xs mb-1">Roll</div>
              <div className="text-white font-mono text-sm">{formatValue(rotationZ)}°</div>
            </div>
          </div>
        </div>
      </div>
    </motion.div>
  );
}
