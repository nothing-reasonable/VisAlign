import { useRef, useState } from 'react';
import { Upload, FileUp } from 'lucide-react';
import { motion } from 'motion/react';

interface UploadAreaProps {
  onFileSelect: (file: File) => void;
}

export function UploadArea({ onFileSelect }: UploadAreaProps) {
  const [isDragging, setIsDragging] = useState(false);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  
  const handleDragOver = (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragging(true);
  };
  
  const handleDragLeave = () => {
    setIsDragging(false);
  };
  
  const handleDrop = (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragging(false);
    
    const files = e.dataTransfer.files;
    if (files.length > 0) {
      const file = files[0];
      setSelectedFile(file);
      onFileSelect(file);
    }
  };
  
  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = e.target.files;
    if (files && files.length > 0) {
      const file = files[0];
      setSelectedFile(file);
      onFileSelect(file);
    }
  };
  
  const handleClick = () => {
    fileInputRef.current?.click();
  };
  
  return (
    <motion.div
      initial={{ opacity: 0, scale: 0.95 }}
      animate={{ opacity: 1, scale: 1 }}
      transition={{ duration: 0.3 }}
      onClick={handleClick}
      onDragOver={handleDragOver}
      onDragLeave={handleDragLeave}
      onDrop={handleDrop}
      className={`
        relative cursor-pointer rounded-xl p-8
        border-2 border-dashed transition-all duration-300
        ${isDragging 
          ? 'border-cyan-400 bg-cyan-500/10 scale-[1.02]' 
          : selectedFile
          ? 'border-cyan-500 bg-cyan-500/5'
          : 'border-zinc-700 bg-zinc-900/50 hover:border-cyan-500/50 hover:bg-zinc-900/80'
        }
      `}
    >
      <input
        ref={fileInputRef}
        type="file"
        accept=".ply,.pcd,.xyz,.txt,.obj,.pt"
        onChange={handleFileChange}
        className="hidden"
      />
      
      <div className="flex flex-col items-center justify-center space-y-4">
        {selectedFile ? (
          <>
            <motion.div
              initial={{ scale: 0 }}
              animate={{ scale: 1 }}
              className="w-16 h-16 rounded-full bg-cyan-500/20 flex items-center justify-center"
            >
              <FileUp className="w-8 h-8 text-cyan-400" />
            </motion.div>
            <div className="text-center">
              <p className="text-cyan-300 font-medium">{selectedFile.name}</p>
              <p className="text-zinc-500 text-sm mt-1">
                {(selectedFile.size / 1024).toFixed(2)} KB
              </p>
            </div>
          </>
        ) : (
          <>
            <div className="w-16 h-16 rounded-full bg-zinc-800/50 flex items-center justify-center border border-zinc-700">
              <Upload className="w-8 h-8 text-zinc-400" />
            </div>
            <div className="text-center">
              <p className="text-zinc-300 font-medium">Upload Point Cloud</p>
              <p className="text-zinc-500 text-sm mt-1">
                Click or drag file here
              </p>
              <p className="text-zinc-600 text-xs mt-2">
                Supports .PLY, .PCD, .XYZ, .TXT, .OBJ, .PT
              </p>
            </div>
          </>
        )}
      </div>
      
      {/* Glow effect on hover */}
      {!selectedFile && (
        <div className="absolute inset-0 rounded-xl opacity-0 hover:opacity-100 transition-opacity duration-300 pointer-events-none">
          <div className="absolute inset-0 rounded-xl bg-gradient-to-r from-cyan-500/0 via-cyan-500/5 to-cyan-500/0" />
        </div>
      )}
    </motion.div>
  );
}