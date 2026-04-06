import { useState } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import { UploadArea } from './components/UploadArea';
import { ProcessButton } from './components/ProcessButton';
import { PointCloudViewer } from './components/PointCloudViewer';
import { MetadataPanel } from './components/MetadataPanel';
import { ChevronLeft } from 'lucide-react';

export default function App() {
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [isProcessing, setIsProcessing] = useState(false);
  const [isProcessed, setIsProcessed] = useState(false);
  const [beforePointCloud, setBeforePointCloud] = useState<{ x: number; y: number; z: number; color: string }[]>([]);
  const [afterPointCloud, setAfterPointCloud] = useState<{ x: number; y: number; z: number; color: string }[]>([]);
  const [metadata, setMetadata] = useState({
    centerX: 0,
    centerY: 0,
    centerZ: 0,
    rotationX: 0,
    rotationY: 0,
    rotationZ: 0,
    pointCount: 0,
  });

  const handleFileSelect = (file: File) => {
    setSelectedFile(file);
    setIsProcessed(false);
  };

  const handleProcess = () => {
    if (!selectedFile) return;

    setIsProcessing(true);

    // Simulate processing with a delay
    setTimeout(() => {
      // Generate "before" point cloud (unaligned, rotated)
      const pointCount = Math.floor(Math.random() * 3000) + 3000;
      const beforePoints: { x: number; y: number; z: number; color: string }[] = [];
      const afterPoints: { x: number; y: number; z: number; color: string }[] = [];
      
      // Random rotation angles for "before" state
      const randomRotX = Math.random() * Math.PI * 0.5 - Math.PI * 0.25;
      const randomRotY = Math.random() * Math.PI * 0.5 - Math.PI * 0.25;
      const randomRotZ = Math.random() * Math.PI * 0.5 - Math.PI * 0.25;
      
      // Random offset for "before" state
      const offsetX = Math.random() * 1.5 - 0.75;
      const offsetY = Math.random() * 1.5 - 0.75;
      const offsetZ = Math.random() * 1.5 - 0.75;
      
      for (let i = 0; i < pointCount; i++) {
        const theta = Math.random() * Math.PI * 2;
        const phi = Math.acos(2 * Math.random() - 1);
        const r = 2 + Math.random() * 0.5;
        
        // Original centered point
        const x = r * Math.sin(phi) * Math.cos(theta);
        const y = r * Math.sin(phi) * Math.sin(theta);
        const z = r * Math.cos(phi);
        
        // Color based on height
        const hue = (y + 3) / 6;
        const color = `hsl(${180 + hue * 60}, 100%, 50%)`;
        
        // Apply rotation and offset for "before" state
        const cosX = Math.cos(randomRotX);
        const sinX = Math.sin(randomRotX);
        const cosY = Math.cos(randomRotY);
        const sinY = Math.sin(randomRotY);
        const cosZ = Math.cos(randomRotZ);
        const sinZ = Math.sin(randomRotZ);
        
        // Rotate around X axis
        let x1 = x;
        let y1 = y * cosX - z * sinX;
        let z1 = y * sinX + z * cosX;
        
        // Rotate around Y axis
        let x2 = x1 * cosY + z1 * sinY;
        let y2 = y1;
        let z2 = -x1 * sinY + z1 * cosY;
        
        // Rotate around Z axis
        let x3 = x2 * cosZ - y2 * sinZ;
        let y3 = x2 * sinZ + y2 * cosZ;
        let z3 = z2;
        
        beforePoints.push({
          x: x3 + offsetX,
          y: y3 + offsetY,
          z: z3 + offsetZ,
          color,
        });
        
        // "After" state is centered and aligned
        afterPoints.push({ x, y, z, color });
      }
      
      setBeforePointCloud(beforePoints);
      setAfterPointCloud(afterPoints);
      
      // Generate metadata based on transformations
      setMetadata({
        centerX: -offsetX,
        centerY: -offsetY,
        centerZ: -offsetZ,
        rotationX: (randomRotX * 180) / Math.PI,
        rotationY: (randomRotY * 180) / Math.PI,
        rotationZ: (randomRotZ * 180) / Math.PI,
        pointCount,
      });

      setIsProcessing(false);
      setIsProcessed(true);
    }, 2000);
  };

  const handleReset = () => {
    setSelectedFile(null);
    setIsProcessed(false);
    setIsProcessing(false);
  };

  return (
    <div className="min-h-screen bg-gradient-to-br from-zinc-950 via-zinc-900 to-zinc-950 text-white">
      {/* Mobile Container */}
      <div className="max-w-md mx-auto min-h-screen bg-zinc-950/50 backdrop-blur-sm shadow-2xl">
        <AnimatePresence mode="wait">
          {!isProcessed ? (
            // Upload Screen
            <motion.div
              key="upload"
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              className="p-6 space-y-6 min-h-screen flex flex-col"
            >
              {/* Header */}
              <div className="pt-4">
                <div className="flex items-center space-x-3 mb-2">
                  <div className="w-10 h-10 rounded-lg bg-gradient-to-br from-cyan-500 to-blue-600 flex items-center justify-center shadow-lg shadow-cyan-500/50">
                    <svg width="24" height="24" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                      <circle cx="6" cy="6" r="1.5" fill="white" />
                      <circle cx="12" cy="6" r="1.5" fill="white" />
                      <circle cx="18" cy="6" r="1.5" fill="white" />
                      <circle cx="6" cy="12" r="1.5" fill="white" />
                      <circle cx="12" cy="12" r="1.5" fill="white" />
                      <circle cx="18" cy="12" r="1.5" fill="white" />
                      <circle cx="6" cy="18" r="1.5" fill="white" />
                      <circle cx="12" cy="18" r="1.5" fill="white" />
                      <circle cx="18" cy="18" r="1.5" fill="white" />
                    </svg>
                  </div>
                  <div>
                    <h1 className="text-xl font-bold tracking-tight">
                      Axeon3D
                    </h1>
                    <p className="text-xs text-zinc-500">Bring Every 3D Model to its True North</p>
                  </div>
                </div>
              </div>

              {/* Upload Area */}
              <div className="flex-1 flex flex-col justify-center space-y-6">
                <UploadArea onFileSelect={handleFileSelect} />

                {/* Process Button */}
                {selectedFile && (
                  <ProcessButton
                    onClick={handleProcess}
                    isProcessing={isProcessing}
                    disabled={!selectedFile}
                  />
                )}
              </div>

              {/* Footer Info */}
              <div className="text-center text-xs text-zinc-600 pb-4">
                <p>Upload a point cloud file to begin processing</p>
              </div>
            </motion.div>
          ) : (
            // Results Screen
            <motion.div
              key="results"
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              className="h-screen flex flex-col"
            >
              {/* Header */}
              <div className="p-4 bg-zinc-950/80 backdrop-blur-sm border-b border-cyan-500/20">
                <div className="flex items-center space-x-3">
                  <button
                    onClick={handleReset}
                    className="w-9 h-9 rounded-lg bg-zinc-900 flex items-center justify-center hover:bg-zinc-800 transition-colors border border-zinc-800"
                  >
                    <ChevronLeft className="w-5 h-5 text-cyan-400" />
                  </button>
                  <div className="flex-1">
                    <h2 className="font-semibold text-sm text-cyan-300">
                      {selectedFile?.name}
                    </h2>
                    <p className="text-xs text-zinc-500">Processing complete</p>
                  </div>
                </div>
              </div>

              {/* Split View Container */}
              <div className="flex-1 flex flex-col overflow-hidden">
                {/* Before/After Comparison - Top 2/3 */}
                <div className="h-2/3 flex flex-col bg-zinc-950">
                  {/* Before View */}
                  <div className="h-1/2 p-2 pb-1">
                    <PointCloudViewer 
                      pointsData={beforePointCloud} 
                      isProcessed={false}
                      title="Before Processing"
                    />
                  </div>
                  
                  {/* Divider */}
                  <div className="px-3 py-1 flex items-center justify-center">
                    <div className="flex-1 h-px bg-gradient-to-r from-transparent via-cyan-500/30 to-transparent" />
                    <div className="px-3 text-xs text-cyan-400 font-medium">
                      ↓ Processed ↓
                    </div>
                    <div className="flex-1 h-px bg-gradient-to-r from-transparent via-cyan-500/30 to-transparent" />
                  </div>
                  
                  {/* After View */}
                  <div className="h-1/2 p-2 pt-1">
                    <PointCloudViewer 
                      pointsData={afterPointCloud} 
                      isProcessed={true}
                      title="After Processing"
                    />
                  </div>
                </div>

                {/* Metadata Panel - Bottom 1/3 */}
                <div className="h-1/3 p-3 bg-gradient-to-b from-zinc-950 to-zinc-900 border-t border-cyan-500/20 overflow-y-auto hide-scrollbar">
                  <MetadataPanel
                    centerX={metadata.centerX}
                    centerY={metadata.centerY}
                    centerZ={metadata.centerZ}
                    rotationX={metadata.rotationX}
                    rotationY={metadata.rotationY}
                    rotationZ={metadata.rotationZ}
                    pointCount={metadata.pointCount}
                  />
                </div>
              </div>
            </motion.div>
          )}
        </AnimatePresence>
      </div>
    </div>
  );
}